package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.audit.AuditDetail;
import ng.ereach.facilityserver.audit.AuditEvent;
import ng.ereach.facilityserver.audit.AuditWriter;
import ng.ereach.facilityserver.iam.dtos.AcceptInvitationRequest;
import ng.ereach.facilityserver.iam.dtos.InvitationResponse;
import ng.ereach.facilityserver.iam.dtos.InviteFirstAdminRequest;
import ng.ereach.facilityserver.iam.dtos.InviteStaffRequest;
import ng.ereach.facilityserver.iam.dtos.UserAccountResponse;
import ng.ereach.facilityserver.iam.entities.FacilityMembership;
import ng.ereach.facilityserver.iam.entities.Invitation;
import ng.ereach.facilityserver.iam.entities.MfaMethod;
import ng.ereach.facilityserver.iam.entities.PractitionerProfile;
import ng.ereach.facilityserver.iam.entities.RoleAssignment;
import ng.ereach.facilityserver.iam.entities.UserAccount;
import ng.ereach.facilityserver.iam.entities.enums.Cadre;
import ng.ereach.facilityserver.iam.entities.enums.StaffRole;
import ng.ereach.facilityserver.iam.errors.IamProblem;
import ng.ereach.facilityserver.iam.errors.UsernameTakenException;
import ng.ereach.facilityserver.iam.repositories.FacilityMembershipRepository;
import ng.ereach.facilityserver.iam.repositories.InvitationRepository;
import ng.ereach.facilityserver.iam.repositories.MfaMethodRepository;
import ng.ereach.facilityserver.iam.repositories.PractitionerProfileRepository;
import ng.ereach.facilityserver.iam.repositories.RoleAssignmentRepository;
import ng.ereach.facilityserver.iam.repositories.UserAccountRepository;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.facilityserver.platform.FacilityDirectory;
import ng.ereach.shared.errors.EReachException;
import ng.ereach.shared.errors.RecordNotFoundException;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.UserId;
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
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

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
	private final PractitionerProfileRepository practitionerProfileRepository;
	private final MfaMethodRepository mfaMethodRepository;
	private final PasswordEncoder passwordEncoder;
	private final FacilityDirectory facilityDirectory;
	private final JoiningCodes joiningCodes;
	private final AuditWriter auditWriter;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbcTemplate;
	private final Clock clock;

	InvitationServiceImpl(InvitationRepository invitationRepository, UserAccountRepository userAccountRepository,
						  FacilityMembershipRepository membershipRepository,
						  RoleAssignmentRepository roleAssignmentRepository,
						  PractitionerProfileRepository practitionerProfileRepository,
						  MfaMethodRepository mfaMethodRepository, PasswordEncoder passwordEncoder,
						  FacilityDirectory facilityDirectory,
						  JoiningCodes joiningCodes, AuditWriter auditWriter,
						  TransactionTemplate transaction, JdbcTemplate jdbcTemplate, Clock clock) {
		this.invitationRepository = invitationRepository;
		this.userAccountRepository = userAccountRepository;
		this.membershipRepository = membershipRepository;
		this.roleAssignmentRepository = roleAssignmentRepository;
		this.practitionerProfileRepository = practitionerProfileRepository;
		this.mfaMethodRepository = mfaMethodRepository;
		this.passwordEncoder = passwordEncoder;
		this.facilityDirectory = facilityDirectory;
		this.joiningCodes = joiningCodes;
		this.auditWriter = auditWriter;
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
			replace(invitationRepository.findByFacilityIdAndAcceptedAtIsNull(facilityId));

			String secret = joiningCodes.newSecret();
			Invitation invitation = new Invitation(facilityId, joiningCodes.hash(secret), Instant.now(clock).plus(LIFETIME),
					List.of(StaffRole.FACILITY_ADMIN), request.fullName().trim(), request.email(), request.validFrom(), request.validTo());
			invitation.setPhone(request.phone());
			invitation.setDepartment(blankToNull(request.department()));
			return saved(invitation, secret, facilityName, "facility.invite_first_admin");
		}));
	}

	@Override
	public InvitationResponse inviteStaff(InviteStaffRequest request) {
		FacilityId facilityId = FacilityContext.getCurrent().facilityId();
		String email = request.email().toLowerCase(Locale.ROOT);
		return transaction.execute(_ -> {
			String facilityName = facilityDirectory.findActiveName(facilityId)
					.orElseThrow(() -> new RecordNotFoundException("This facility is no longer active."));
			oneAtATime(facilityId);
			UserAccount account = userAccountRepository.findByEmail(email).orElse(null);
			if (account != null && stillBelongs(account, facilityId)) {
				throw new EReachException(IamProblem.ALREADY_MEMBER, "Change their roles instead of inviting them again.");
			}
			replace(invitationRepository.findByFacilityIdAndEmailAndAcceptedAtIsNull(facilityId, email));

			String secret = joiningCodes.newSecret();
			Invitation invitation = new Invitation(facilityId, joiningCodes.hash(secret), Instant.now(clock).plus(LIFETIME),
					request.roles().stream().distinct().map(StaffRole::fromCode).toList(), request.fullName().trim(), email,
					request.validFrom(), request.validTo());
			invitation.setPhone(request.phone());
			invitation.setDepartment(blankToNull(request.department()));
			if (request.licence() != null) {
				addLicence(invitation, request.licence(), account);
			}
			return saved(invitation, secret, facilityName, "invitation.create");
		});
	}

	/** A suspended membership, or one that has not started, still counts: the admin changes it rather than inviting again. */
	private boolean stillBelongs(UserAccount account, FacilityId facilityId) {
		LocalDate today = LocalDate.now(clock.withZone(NIGERIA));
		return membershipRepository.findByUserAccountIdAndFacilityId(account.getId(), facilityId).stream()
				.anyMatch(membership -> !membership.isOverOn(today));
	}

	private void addLicence(Invitation invitation, InviteStaffRequest.Licence licence, @Nullable UserAccount account) {
		Cadre cadre = Cadre.fromCode(licence.cadre());
		String number = licence.licenceNumber().trim();
		practitionerProfileRepository.findByLicenceBodyAndLicenceNumber(cadre.getLicenceBody(), number)
				.filter(profile -> account == null || !profile.getUserAccountId().equals(account.getId()))
				.ifPresent(_ -> {
					throw licenceTaken();
				});
		invitation.setLicence(cadre, number, blankToNull(licence.specialty()));
	}

	private void replace(List<Invitation> unused) {
		invitationRepository.deleteAll(unused);
		// Hibernate runs deletes after inserts, so the replaced ones must go before the new one is saved.
		invitationRepository.flush();
	}

	/** Saves it and shows the code, this once. */
	private InvitationResponse saved(Invitation invitation, String secret, String facilityName, String action) {
		invitationRepository.saveAndFlush(invitation);
		auditWriter.record(event(action, invitation));
		return new InvitationResponse(invitation.getId().toString(), invitation.getFacilityId().toString(), facilityName,
				invitation.getFullName(), invitation.getEmail(), joiningCodes.codeFor(secret), invitation.getExpiresAt());
	}

	private static AuditEvent event(String action, Invitation invitation) {
		return AuditEvent.done(action, "invitation", invitation.getId())
				.with(AuditDetail.ROLE_CODES, invitation.getRoles().stream().map(StaffRole::getCode).toList());
	}

	private static EReachException licenceTaken() {
		return new EReachException(IamProblem.LICENCE_TAKEN, "Check the licence number with the person it belongs to.");
	}

	/**
	 * The code says which facility this is for, and a transaction's facility is set when it starts. So one short
	 * transaction reads the invitation, and a second, inside its facility, checks it again under a lock and writes
	 * everything. The slow hashing happens between them, only for a code that works. The new person is the author.
	 */
	@Override
	public UserAccountResponse accept(AcceptInvitationRequest request) {
		byte[] codeHash = hashOf(request.joiningCode());
		Invitation found = openInvitation(codeHash);

		UserAccount account = new UserAccount(request.username(), found.getFullName(), found.getEmail(), found.getPhone(),
				passwordEncoder.encode(request.password()), passwordEncoder.encode(request.pin()));
		return insideItsFacility(found, account.getId(), () -> join(account,
				checked(stillOpen(invitationRepository.findLockedByCodeHash(codeHash)), request)));
	}

	@Override
	public boolean joinWithAccount(String joiningCode, UserId userId) {
		byte[] codeHash = hashOf(joiningCode);
		Invitation found = openInvitation(codeHash);
		return insideItsFacility(found, userId, () ->
				joinAgain(userId, stillOpen(invitationRepository.findLockedByCodeHash(codeHash))));
	}

	private byte[] hashOf(String joiningCode) {
		String secret = joiningCodes.secretIn(joiningCode);
		if (secret == null) {
			throw invalidCode();
		}
		return joiningCodes.hash(secret);
	}

	private Invitation openInvitation(byte[] codeHash) {
		return transaction.execute(_ -> {
			revealInvitation(codeHash);
			return stillOpen(invitationRepository.findByCodeHash(codeHash));
		});
	}

	private <T> T insideItsFacility(Invitation found, UserId author, Supplier<T> step) {
		try {
			return FacilityContext.callWithContext(FacilityContext.forFacility(found.getFacilityId(), author),
					() -> transaction.execute(_ -> step.get()));
		} catch (DataIntegrityViolationException refused) {
			String constraint = refused.getCause() instanceof ConstraintViolationException violation
					? violation.getConstraintName() : null;
			throw switch (constraint) {
				case "ux_user_account_username" -> new UsernameTakenException(); // taken by someone else a moment ago
				case "ux_practitioner_profile_licence" -> licenceTaken(); // two invitations named the same licence
				case null, default -> refused;
			};
		}
	}

	private UserAccountResponse join(UserAccount account, Invitation invitation) {
		Instant now = Instant.now(clock);
		boolean atOnce = invitation.getRoles().stream().anyMatch(StaffRole::needsMfaAtOnce);
		account.setMfaRequiredBy(atOnce ? now : now.plus(MFA_GRACE));
		userAccountRepository.saveAndFlush(account);
		addMembership(account, invitation, now);
		if (invitation.getCadre() != null) {
			addProfile(account, invitation);
		}
		return UserAccountResponse.fromEntity(account);
	}

	private boolean joinAgain(UserId userId, Invitation invitation) {
		Instant now = Instant.now(clock);
		UserAccount account = userAccountRepository.findLockedById(userId)
				.orElseThrow(() -> new RecordNotFoundException("This account no longer exists."));
		if (!account.getEmail().equals(invitation.getEmail())) {
			throw new EReachException(IamProblem.INVITATION_FOR_SOMEONE_ELSE,
					"Ask the person who invited you to use the email address of your account.");
		}
		if (stillBelongs(account, invitation.getFacilityId())) {
			throw new EReachException(IamProblem.ALREADY_MEMBER, "Choose it in the facility switcher.");
		}
		retireOldMembership(account, invitation.getFacilityId());
		addMembership(account, invitation, now);
		if (invitation.getCadre() != null) {
			practitionerProfileRepository.findByUserAccountId(userId).ifPresentOrElse(profile -> {
				if (!profile.isLicence(invitation.getCadre().getLicenceBody(), invitation.getLicenceNumber())) {
					throw new EReachException(IamProblem.LICENCE_DIFFERS,
							"Ask the person who invited you to check the licence number.");
				}
			}, () -> addProfile(account, invitation));
		}

		boolean hasMfa = mfaMethodRepository.findByUserAccount(account).stream().anyMatch(MfaMethod::isConfirmed);
		boolean mfaAtOnce = !hasMfa && invitation.getRoles().stream().anyMatch(StaffRole::needsMfaAtOnce);
		if (mfaAtOnce) {
			account.setMfaRequiredBy(now);
		}
		return mfaAtOnce;
	}

	/** There is one live membership per person here, so the one that is over goes, with its roles; the rows stay. */
	private void retireOldMembership(UserAccount account, FacilityId facilityId) {
		for (FacilityMembership over : membershipRepository.findByUserAccountIdAndFacilityId(account.getId(), facilityId)) {
			roleAssignmentRepository.deleteAll(roleAssignmentRepository.findByMembershipId(over.getId()));
			membershipRepository.delete(over);
		}
		membershipRepository.flush(); // Hibernate runs deletes after inserts
	}

	private void addProfile(UserAccount account, Invitation invitation) {
		practitionerProfileRepository.saveAndFlush(new PractitionerProfile(account.getId(), invitation.getCadre(),
				invitation.getLicenceNumber(), invitation.getSpecialty()));
	}

	/** Uses the invitation up for a membership with its roles. */
	private void addMembership(UserAccount account, Invitation invitation, Instant now) {
		FacilityMembership membership = membershipRepository.saveAndFlush(new FacilityMembership(invitation.getFacilityId(),
				account.getId(), invitation.getDepartment(), invitation.getValidFrom(), invitation.getValidTo()));
		for (StaffRole role : invitation.getRoles()) {
			roleAssignmentRepository.save(new RoleAssignment(membership, role));
		}
		invitation.accept(account.getId(), now);
		invitationRepository.flush();
		auditWriter.record(event("invitation.accept", invitation));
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
