package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.iam.dtos.AcceptInvitationRequest;
import ng.ereach.facilityserver.iam.dtos.InvitationResponse;
import ng.ereach.facilityserver.iam.dtos.InviteFirstAdminRequest;
import ng.ereach.facilityserver.iam.dtos.UserAccountResponse;
import ng.ereach.facilityserver.iam.entities.FacilityMembership;
import ng.ereach.facilityserver.iam.entities.Invitation;
import ng.ereach.facilityserver.iam.entities.RoleAssignment;
import ng.ereach.facilityserver.iam.entities.UserAccount;
import ng.ereach.facilityserver.iam.entities.enums.StaffRole;
import ng.ereach.facilityserver.iam.errors.IamProblem;
import ng.ereach.facilityserver.iam.errors.UsernameTakenException;
import ng.ereach.facilityserver.iam.repositories.FacilityMembershipRepository;
import ng.ereach.facilityserver.iam.repositories.InvitationRepository;
import ng.ereach.facilityserver.iam.repositories.RoleAssignmentRepository;
import ng.ereach.facilityserver.iam.repositories.UserAccountRepository;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.facilityserver.platform.FacilityDirectory;
import ng.ereach.shared.errors.EReachException;
import ng.ereach.shared.errors.RecordNotFoundException;
import ng.ereach.shared.id.FacilityId;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

@Service
class InvitationServiceImpl implements InvitationService {

	private static final Duration LIFETIME = Duration.ofDays(7);
	/** How long a person whose role is not elevated may work without MFA (D-028). */
	private static final Duration MFA_GRACE = Duration.ofDays(30);
	private static final ZoneId NIGERIA = ZoneId.of("Africa/Lagos");

	private final InvitationRepository invitationRepository;
	private final UserAccountRepository userAccountRepository;
	private final FacilityMembershipRepository membershipRepository;
	private final RoleAssignmentRepository roleAssignmentRepository;
	private final PasswordEncoder passwordEncoder;
	private final FacilityDirectory facilityDirectory;
	private final JoiningCodes joiningCodes;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbcTemplate;
	private final Clock clock;

	InvitationServiceImpl(InvitationRepository invitationRepository, UserAccountRepository userAccountRepository,
						  FacilityMembershipRepository membershipRepository,
						  RoleAssignmentRepository roleAssignmentRepository, PasswordEncoder passwordEncoder,
						  FacilityDirectory facilityDirectory,
						  JoiningCodes joiningCodes, TransactionTemplate transaction, JdbcTemplate jdbcTemplate, Clock clock) {
		this.invitationRepository = invitationRepository;
		this.userAccountRepository = userAccountRepository;
		this.membershipRepository = membershipRepository;
		this.roleAssignmentRepository = roleAssignmentRepository;
		this.passwordEncoder = passwordEncoder;
		this.facilityDirectory = facilityDirectory;
		this.joiningCodes = joiningCodes;
		this.transaction = transaction;
		this.jdbcTemplate = jdbcTemplate;
		this.clock = clock;
	}

	/**
	 * The operator belongs to no facility, so this one request enters the facility it names. The facility is set when a
	 * transaction starts, so it must start its own here; the safe retries leave invitations out, which ensures that.
	 */
	@Override
	public InvitationResponse inviteFirstAdmin(FacilityId facilityId, InviteFirstAdminRequest request) {
		FacilityContext insideFacility = FacilityContext.forFacility(facilityId, FacilityContext.getCurrent().userId());
		return FacilityContext.callWithContext(insideFacility, () -> transaction.execute(_ -> {
			String facilityName = facilityDirectory.findActiveName(facilityId)
					.orElseThrow(() -> new RecordNotFoundException("No active facility has this ID."));
			oneAtATime(facilityId);
			if (hasCurrentAdmin(facilityId)) {
				throw new EReachException(IamProblem.FACILITY_HAS_ADMIN, "Its facility admin invites everyone else.");
			}
			invitationRepository.deleteAll(invitationRepository.findByFacilityIdAndAcceptedAtIsNull(facilityId));
			// Hibernate runs deletes after inserts, so the replaced ones must go before the new one is saved.
			invitationRepository.flush();

			String secret = joiningCodes.newSecret();
			Invitation invitation = new Invitation(facilityId, joiningCodes.hash(secret), Instant.now(clock).plus(LIFETIME),
					List.of(StaffRole.FACILITY_ADMIN), request.fullName().trim(), request.email(), request.validFrom(), request.validTo());
			invitation.setPhone(request.phone());
			invitation.setDepartment(blankToNull(request.department()));
			invitationRepository.saveAndFlush(invitation);
			// The audit event of a new invitation waits for ER-009.
			return new InvitationResponse(invitation.getId().toString(), facilityId.toString(), facilityName,
					invitation.getFullName(), invitation.getEmail(), joiningCodes.codeFor(secret), invitation.getExpiresAt());
		}));
	}

	/**
	 * The code says which facility this is for, and a transaction's facility is set when it starts. So one short
	 * transaction reads the invitation, and a second, inside its facility, checks it again under a lock and writes
	 * everything. The slow hashing happens between them, only for a code that works. The new person is the author.
	 */
	@Override
	public UserAccountResponse accept(AcceptInvitationRequest request) {
		String secret = joiningCodes.secretIn(request.joiningCode());
		if (secret == null) {
			throw invalidCode();
		}
		byte[] codeHash = joiningCodes.hash(secret);
		Invitation found = transaction.execute(_ -> {
			revealInvitation(codeHash);
			return stillOpen(invitationRepository.findByCodeHash(codeHash));
		});

		UserAccount account = new UserAccount(request.username(), found.getFullName(), found.getEmail(), found.getPhone(),
				passwordEncoder.encode(request.password()), passwordEncoder.encode(request.pin()));
		try {
			return FacilityContext.callWithContext(FacilityContext.forFacility(found.getFacilityId(), account.getId()),
					() -> transaction.execute(_ -> join(account,
							checked(stillOpen(invitationRepository.findLockedByCodeHash(codeHash)), request))));
		} catch (DataIntegrityViolationException refused) {
			if (refused.getCause() instanceof ConstraintViolationException violation
					&& "ux_user_account_username".equals(violation.getConstraintName())) {
				throw new UsernameTakenException(); // taken by someone else a moment ago
			}
			throw refused;
		}
	}

	private UserAccountResponse join(UserAccount account, Invitation invitation) {
		Instant now = Instant.now(clock);
		boolean atOnce = invitation.getRoles().stream().anyMatch(StaffRole::needsMfaAtOnce);
		account.setMfaRequiredBy(atOnce ? now : now.plus(MFA_GRACE));
		userAccountRepository.saveAndFlush(account);

		FacilityMembership membership = membershipRepository.saveAndFlush(new FacilityMembership(invitation.getFacilityId(),
				account.getId(), invitation.getDepartment(), invitation.getValidFrom(), invitation.getValidTo()));
		for (StaffRole role : invitation.getRoles()) {
			roleAssignmentRepository.save(new RoleAssignment(membership, role));
		}
		invitation.accept(account.getId(), now);
		invitationRepository.flush();
		// The audit event of joining waits for ER-009.
		return UserAccountResponse.fromEntity(account);
	}

	private Invitation stillOpen(Optional<Invitation> found) {
		return found.filter(invitation -> invitation.isOpen(Instant.now(clock)))
				.orElseThrow(InvitationServiceImpl::invalidCode);
	}

	private Invitation checked(Invitation invitation, AcceptInvitationRequest request) {
		if (userAccountRepository.existsByEmail(invitation.getEmail())) {
			throw new EReachException(IamProblem.ACCOUNT_EXISTS,
					"Sign in with that account, then join this facility from the facility switcher with the same code.");
		}
		if (userAccountRepository.existsByUsernameIgnoreCase(request.username())) {
			throw new UsernameTakenException();
		}
		return invitation;
	}

	private static EReachException invalidCode() {
		return new EReachException(IamProblem.JOINING_CODE_INVALID,
				"Check the code, or ask the person who invited you for a new one.");
	}

	/** Lets this transaction read the one invitation with this code, whatever its facility (V8). */
	private void revealInvitation(byte[] codeHash) {
		jdbcTemplate.query("SELECT set_config('app.invitation_code_hash', ?, true)", _ -> null,
				HexFormat.of().formatHex(codeHash));
	}

	/** Two invitations sent together would each miss the other, and both codes would work. */
	private void oneAtATime(FacilityId facilityId) {
		jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", _ -> null, "invitation:" + facilityId);
	}

	private boolean hasCurrentAdmin(FacilityId facilityId) {
		return Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
				SELECT EXISTS (
				    SELECT 1 FROM role_assignment r
				    JOIN facility_membership m ON m.facility_id = r.facility_id AND m.id = r.membership_id
				    WHERE r.facility_id = ? AND r.role_code = 'facility_admin' AND r.deleted_at IS NULL
				      AND m.deleted_at IS NULL AND m.status = 'active' AND (m.valid_to IS NULL OR m.valid_to >= ?))
				""", Boolean.class, facilityId.uuid(), LocalDate.now(clock.withZone(NIGERIA))));
	}

	private static @Nullable String blankToNull(@Nullable String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
