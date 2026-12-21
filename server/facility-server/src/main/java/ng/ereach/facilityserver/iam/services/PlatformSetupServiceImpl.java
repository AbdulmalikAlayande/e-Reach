package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.audit.AuditEvent;
import ng.ereach.facilityserver.audit.AuditWriter;
import ng.ereach.facilityserver.iam.dtos.CreatePlatformOperatorRequest;
import ng.ereach.facilityserver.iam.dtos.UserAccountResponse;
import ng.ereach.facilityserver.iam.entities.UserAccount;
import ng.ereach.facilityserver.iam.errors.UsernameTakenException;
import ng.ereach.facilityserver.iam.repositories.MfaMethodRepository;
import ng.ereach.facilityserver.iam.repositories.UserAccountRepository;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.shared.errors.RecordNotFoundException;
import ng.ereach.shared.id.SystemActors;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Creates the first platform operator. Nobody is signed in on a new server, so the work runs as the INSTALLER
 * system actor (ADR-018), whose ID the database writes into the author columns. It runs in one transaction that
 * first takes a PostgreSQL advisory lock, so two attempts at the same moment run one after the other and leave one
 * operator, and it answers 404 once an operator has confirmed MFA (D-024). MFA setup itself happens after sign-in
 * (D-036).
 */
@Service
class PlatformSetupServiceImpl implements PlatformSetupService {

	/** The advisory lock creating the operator and confirming their MFA take; any fixed number nothing else uses. */
	static final long SETUP_LOCK = 0x45_52_45_41_43_48_31L; // "EREACH1"

	private final JdbcTemplate jdbcTemplate;
	private final UserAccountRepository userAccountRepository;
	private final MfaMethodRepository mfaMethodRepository;
	private final PasswordEncoder passwordEncoder;
	private final AuditWriter auditWriter;
	private final TransactionTemplate transaction;
	private final Clock clock;

	PlatformSetupServiceImpl(UserAccountRepository userAccountRepository, MfaMethodRepository mfaMethodRepository,
								PasswordEncoder passwordEncoder, AuditWriter auditWriter,
								TransactionTemplate transaction, JdbcTemplate jdbcTemplate,
								Clock clock) {
		this.jdbcTemplate = jdbcTemplate;
		this.userAccountRepository = userAccountRepository;
		this.mfaMethodRepository = mfaMethodRepository;
		this.passwordEncoder = passwordEncoder;
		this.auditWriter = auditWriter;
		this.transaction = transaction;
		this.clock = clock;
	}

	@Override
	public UserAccountResponse createPlatformOperator(CreatePlatformOperatorRequest request) {
		return FacilityContext.callWithContext(FacilityContext.forUserOnly(SystemActors.INSTALLER),
				() -> transaction.execute(_ -> create(request)));
	}

	private UserAccountResponse create(CreatePlatformOperatorRequest request) {
		jdbcTemplate.query("SELECT pg_advisory_xact_lock(?)", _ -> null, SETUP_LOCK);
		if (mfaMethodRepository.existsByUserAccountPlatformOperatorTrueAndConfirmedAtIsNotNull()) {
			throw new RecordNotFoundException("This server is already set up.");
		}
		List<UserAccount> unconfirmed = userAccountRepository.findByPlatformOperatorTrue();
		for (UserAccount abandoned : unconfirmed) {
			mfaMethodRepository.deleteAll(mfaMethodRepository.findByUserAccount(abandoned));
			userAccountRepository.delete(abandoned);
		}
		// Soft deletes run after inserts when Hibernate flushes, so flush now, before the new account
		// takes the same username and email.
		userAccountRepository.flush();

		if (userAccountRepository.existsByUsernameIgnoreCase(request.username())) {
			throw new UsernameTakenException();
		}

		UserAccount operator = new UserAccount(request.username(), request.fullName().trim(), request.email(),
				blankToNull(request.phone()), passwordEncoder.encode(request.password()), passwordEncoder.encode(request.pin()));
		operator.makePlatformOperator();
		operator.setMfaRequiredBy(Instant.now(clock)); // an elevated role needs MFA at once (D-028)
		userAccountRepository.saveAndFlush(operator);
		auditWriter.record(AuditEvent.done("platform_operator.create", "user_account", operator.getId().uuid()));
		return UserAccountResponse.fromEntity(operator);
	}

	/** The phone is optional: absent or blank is stored as null. */
	private static @Nullable String blankToNull(@Nullable String value) {
		return value == null || value.isBlank() ? null : value;
	}
}
