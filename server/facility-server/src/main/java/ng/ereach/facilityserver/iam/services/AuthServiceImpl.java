package ng.ereach.facilityserver.iam.services;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import ng.ereach.facilityserver.iam.dtos.FacilityChoice;
import ng.ereach.facilityserver.iam.dtos.JoinFacilityRequest;
import ng.ereach.facilityserver.iam.dtos.MfaResponse;
import ng.ereach.facilityserver.iam.dtos.MfaVerifyRequest;
import ng.ereach.facilityserver.iam.dtos.SessionResponse;
import ng.ereach.facilityserver.iam.dtos.SignInRequest;
import ng.ereach.facilityserver.iam.dtos.SignInResponse;
import ng.ereach.facilityserver.iam.dtos.SignInStage;
import ng.ereach.facilityserver.iam.dtos.SignInWithMfaRequest;
import ng.ereach.facilityserver.iam.entities.MfaMethod;
import ng.ereach.facilityserver.iam.entities.UserAccount;
import ng.ereach.facilityserver.iam.entities.enums.UserAccountKind;
import ng.ereach.facilityserver.iam.entities.enums.UserAccountStatus;
import ng.ereach.facilityserver.iam.errors.IamProblem;
import ng.ereach.facilityserver.iam.errors.InvalidCredentialsException;
import ng.ereach.facilityserver.iam.errors.InvalidMfaCodeException;
import ng.ereach.facilityserver.iam.errors.MfaMethodNotConfirmedException;
import ng.ereach.facilityserver.iam.repositories.MfaMethodRepository;
import ng.ereach.facilityserver.iam.repositories.UserAccountRepository;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.shared.errors.CommonProblem;
import ng.ereach.shared.errors.EReachException;
import ng.ereach.shared.errors.RecordNotFoundException;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.UserId;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Sign-in in stages (D-036). The password check and the throttle run before anyone is known, so outside any
 * {@code FacilityContext}; the throttle table has no author columns. Every MFA step writes {@code mfa_method}, so it
 * runs as the account itself. A failed step's transaction rolls back, and the failure is then recorded in a
 * transaction of its own.
 */
@Service
class AuthServiceImpl implements AuthService {

	private final UserAccountRepository userAccountRepository;
	private final MfaMethodRepository mfaMethodRepository;
	private final MFAService mfaService;
	private final MembershipService membershipService;
	private final InvitationService invitationService;
	private final PinCheck pinCheck;
	private final FindByIndexNameSessionRepository<? extends Session> sessions;
	private final PasswordEncoder passwordEncoder;
	private final SignInThrottleService throttleService;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbcTemplate;
	private final Clock clock;
	/** The hash of a password nobody has, checked when there is no usable account. */
	private final String unusableHash;
	private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

	AuthServiceImpl(UserAccountRepository userAccountRepository, MfaMethodRepository mfaMethodRepository,
					MFAService mfaService, MembershipService membershipService,
					InvitationService invitationService, PinCheck pinCheck,
					FindByIndexNameSessionRepository<? extends Session> sessions, PasswordEncoder passwordEncoder,
					SignInThrottleService throttleService,
					TransactionTemplate transaction, JdbcTemplate jdbcTemplate, Clock clock) {
		this.userAccountRepository = userAccountRepository;
		this.mfaMethodRepository = mfaMethodRepository;
		this.mfaService = mfaService;
		this.membershipService = membershipService;
		this.invitationService = invitationService;
		this.pinCheck = pinCheck;
		this.sessions = sessions;
		this.passwordEncoder = passwordEncoder;
		this.throttleService = throttleService;
		this.transaction = transaction;
		this.jdbcTemplate = jdbcTemplate;
		this.clock = clock;
		this.unusableHash = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	// ------------------------------------------------------------------ password (items 2 and 3)

	@Override
	public SignInResponse signIn(SignInRequest request, HttpServletRequest servletRequest,
								 HttpServletResponse servletResponse) {
		InetAddress clientIp = clientIp(servletRequest);
		PendingSignIn next = transaction.execute(_ -> checkPassword(request, clientIp));
		if (next == null) {
			throw new InvalidCredentialsException();
		}
		return next.withSession(this, servletRequest, servletResponse);
	}

	/** Null for any failure. A right password does not clear the row: only a finished sign-in does. */
	private @Nullable PendingSignIn checkPassword(SignInRequest request, InetAddress clientIp) {
		try {
			throttleService.checkPasswordAllowed(request.username(), clientIp);
		} catch (SignInThrottleService.ThrottledSignInException ignored) {
			return null;
		}
		UserAccount account = activePersonWithPassword(request.username(), request.password());
		if (account == null) {
			throttleService.recordPasswordFailure(request.username(), clientIp);
			return null;
		}

		List<String> methods = confirmedMethods(account);
		Instant deadline = account.getMfaRequiredBy();
		SignInStage stage;
		if (!methods.isEmpty()) {
			stage = SignInStage.MFA_CODE;
		} else if (deadline != null && !Instant.now(clock).isBefore(deadline)) {
			stage = SignInStage.MFA_SETUP; // from the deadline, sign-in cannot finish without MFA (D-028)
		} else {
			stage = SignInStage.SIGNED_IN;
			throttleService.resetFailures(request.username(), clientIp);
		}
		return new PendingSignIn(new SignedInUser(account.getId().uuid(), account.getUsername()), stage, methods,
				methods.isEmpty() ? deadline : null);
	}

	// ------------------------------------------------------------------ the code after the password (item 4)

	@Override
	public SignInResponse verifyMfa(MfaVerifyRequest request, HttpServletRequest servletRequest,
									HttpServletResponse servletResponse) {
		SignedInUser user = currentUser();
		InetAddress clientIp = clientIp(servletRequest);
		CodeResult result = asUser(user, () -> checkCode(user, request, clientIp));
		if (result == CodeResult.ACCEPTED) {
			finishSignIn(user, servletRequest, servletResponse);
			return SignInResponse.signedIn();
		}
		if (result == CodeResult.LAST_TRY_USED) {
			endSession(servletRequest); // the password is needed again (D-045)
		}
		throw new InvalidCredentialsException();
	}

	private enum CodeResult { ACCEPTED, REFUSED, LAST_TRY_USED }

	/** Checks the limit and the code and records the result in one transaction, so codes sent together count singly. */
	private CodeResult checkCode(SignedInUser user, MfaVerifyRequest request, InetAddress clientIp) {
		try {
			throttleService.checkPasswordAllowed(user.username(), clientIp);
			mfaService.verifyMfa(account(user), request.method(), request.code());
			throttleService.resetFailures(user.username(), clientIp);
			return CodeResult.ACCEPTED;
		} catch (SignInThrottleService.ThrottledSignInException duringADelay) {
			return CodeResult.REFUSED;
		} catch (InvalidMfaCodeException | MfaMethodNotConfirmedException | RecordNotFoundException wrongCode) {
			int failures = throttleService.recordPasswordFailure(user.username(), clientIp);
			return failures >= SignInThrottleService.MAX_FAILURES ? CodeResult.LAST_TRY_USED : CodeResult.REFUSED;
		}
	}

	// ------------------------------------------------------------------ password plus code together (item 6)

	@Override
	public SignInResponse signInWithMfa(SignInWithMfaRequest request, HttpServletRequest servletRequest,
										HttpServletResponse servletResponse) {
		InetAddress clientIp = clientIp(servletRequest);
		// Refuses cheaply before the slow password hash; checkPasswordAndCode checks again, under the same lock.
		Boolean waiting = transaction.execute(_ -> {
			try {
				throttleService.checkMfaAllowed(request.username(), clientIp);
				return false;
			} catch (SignInThrottleService.ThrottledSignInException duringADelay) {
				return true;
			}
		});
		if (!Boolean.FALSE.equals(waiting)) {
			throw new InvalidCredentialsException();
		}

		UserAccount account = transaction.execute(_ -> activePersonWithPassword(request.username(), request.password()));
		if (account == null) {
			transaction.executeWithoutResult(_ -> checkPasswordAndCode(null, request, clientIp));
			throw new InvalidCredentialsException();
		}
		SignedInUser user = new SignedInUser(account.getId().uuid(), account.getUsername());
		if (!asUser(user, () -> checkPasswordAndCode(user, request, clientIp))) {
			throw new InvalidCredentialsException();
		}
		// The facility admin alert and the audit event wait for ER-009 (D-037).
		finishSignIn(user, servletRequest, servletResponse);
		return SignInResponse.signedIn();
	}

	/**
	 * Checks the limit and the code and records the result in one transaction, so attempts sent together count
	 * singly. The user is null when the password was wrong. Every failure looks the same: a wrong password, a wrong
	 * or used code, an unknown method, or no confirmed method.
	 */
	private boolean checkPasswordAndCode(@Nullable SignedInUser user, SignInWithMfaRequest request,
										 InetAddress clientIp) {
		try {
			throttleService.checkMfaAllowed(request.username(), clientIp);
		} catch (SignInThrottleService.ThrottledSignInException duringADelay) {
			return false;
		}
		if (user != null) {
			try {
				mfaService.verifyMfa(account(user), request.method(), request.code());
				throttleService.resetFailures(request.username(), clientIp);
				return true;
			} catch (EReachException wrongCode) {
				// Counted below.
			}
		}
		throttleService.recordMfaFailure(request.username(), clientIp);
		return false;
	}

	// ------------------------------------------------------------------ MFA setup for the signed-in account

	@Override
	public MfaResponse startMfaSetup(String method) {
		SignedInUser user = currentUser();
		return asUser(user, () -> mfaService.setupMfa(account(user), method));
	}

	@Override
	public MfaResponse confirmMfaSetup(String method, String code, HttpServletRequest servletRequest,
									   HttpServletResponse servletResponse) {
		SignedInUser user = currentUser();
		MfaResponse confirmed = asUser(user, () -> {
			UserAccount account = account(user);
			if (account.isPlatformOperator()) {
				// Confirming the first operator closes the set-up path, so wait for any run of it to finish.
				jdbcTemplate.query("SELECT pg_advisory_xact_lock(?)", _ -> null, PlatformSetupServiceImpl.SETUP_LOCK);
			}
			return mfaService.confirmMfa(account, method, code);
		});
		if (currentStage() == SignInStage.MFA_SETUP) {
			transaction.executeWithoutResult(_ -> throttleService.resetFailures(user.username(), clientIp(servletRequest)));
			finishSignIn(user, servletRequest, servletResponse);
		}
		return confirmed;
	}

	@Override
	public SessionResponse currentSession() {
		return describe(currentUser(), currentStage());
	}

	@Override
	public SessionResponse selectFacility(FacilityId facilityId, HttpServletRequest servletRequest,
										  HttpServletResponse servletResponse) {
		SignedInUser user = currentUser();
		if (membershipService.currentFacility(new UserId(user.userId()), facilityId).isEmpty()) {
			throw new RecordNotFoundException("You cannot work in this facility now.");
		}
		// The audit event of switching facility waits for ER-009.
		SignedInUser inside = user.in(facilityId.uuid());
		promote(inside, SignInStage.SIGNED_IN, servletRequest, servletResponse);
		return describe(inside, SignInStage.SIGNED_IN);
	}

	@Override
	public SessionResponse joinFacility(JoinFacilityRequest request, HttpServletRequest servletRequest,
										HttpServletResponse servletResponse) {
		SignedInUser user = currentUser();
		UserId userId = new UserId(user.userId());
		// Its own transaction, so a wrong PIN is counted even though the request is refused.
		switch (asUser(user, () -> pinCheck.check(userId, request.pin()))) {
			case WRONG -> throw new EReachException(IamProblem.INVALID_PIN, "Check the PIN you chose for this account.");
			case SIGN_IN_AGAIN -> {
				endSession(servletRequest);
				throw new EReachException(CommonProblem.AUTHENTICATION_REQUIRED, "Too many wrong PINs. Sign in again.");
			}
			case RIGHT -> { }
		}
		if (!invitationService.joinWithAccount(request.joiningCode(), userId)) {
			promote(user, SignInStage.SIGNED_IN, servletRequest, servletResponse);
			return describe(user, SignInStage.SIGNED_IN);
		}
		// The new role may not be used before MFA is set up (D-028), in this session or in any other.
		String thisSession = servletRequest.getSession().getId();
		sessions.findByPrincipalName(userId.toString()).keySet().stream()
				.filter(id -> !id.equals(thisSession)).forEach(sessions::deleteById);
		SignedInUser outside = new SignedInUser(user.userId(), user.username());
		promote(outside, SignInStage.MFA_SETUP, servletRequest, servletResponse);
		return describe(outside, SignInStage.MFA_SETUP);
	}

	private SessionResponse describe(SignedInUser user, SignInStage stage) {
		if (stage != SignInStage.SIGNED_IN) {
			return new SessionResponse(user.username(), stage, null, List.of());
		}
		List<FacilityChoice> facilities = membershipService.currentFacilities(new UserId(user.userId()));
		FacilityChoice chosen = user.facilityId() == null ? null : facilities.stream()
				.filter(facility -> facility.id().equals(user.facilityId().toString())).findFirst().orElse(null);
		return new SessionResponse(user.username(), stage, chosen, facilities);
	}

	@Override
	public void signOut(HttpServletRequest servletRequest) {
		endSession(servletRequest);
	}

	// ------------------------------------------------------------------ helpers

	private @Nullable UserAccount activePersonWithPassword(String username, String password) {
		UserAccount account = userAccountRepository.findByUsernameIgnoreCase(username).orElse(null);
		boolean usable = account != null
				&& account.getKind() == UserAccountKind.PERSON
				&& account.getStatus() == UserAccountStatus.ACTIVE
				&& account.getPasswordHash() != null;
		// One hash is checked either way, so a quick answer never shows that an account does not exist (D-025).
		boolean matches = passwordEncoder.matches(password, usable ? account.getPasswordHash() : unusableHash);
		return usable && matches ? account : null;
	}

	private List<String> confirmedMethods(UserAccount account) {
		return mfaMethodRepository.findByUserAccount(account).stream()
				.filter(MfaMethod::isConfirmed)
				.map(method -> method.getType().getMethodType())
				.toList();
	}

	private UserAccount account(SignedInUser user) {
		return userAccountRepository.findById(new UserId(user.userId()))
				.orElseThrow(() -> new RecordNotFoundException("This account no longer exists."));
	}

	/** Runs one step as the account itself, in one transaction, so the database names it as the author. */
	private <T> T asUser(SignedInUser user, Supplier<T> step) {
		return FacilityContext.callWithContext(FacilityContext.forUserOnly(new UserId(user.userId())),
				() -> transaction.execute(_ -> step.get()));
	}

	private static SignedInUser currentUser() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof SignedInUser user)) {
			throw new IllegalStateException("The security rules let an unsigned request through");
		}
		return user;
	}

	private static SignInStage currentStage() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication.getAuthorities().stream()
				.map(GrantedAuthority::getAuthority)
				.map(SignInStage::valueOf)
				.findFirst()
				.orElseThrow();
	}

	private void finishSignIn(SignedInUser user, HttpServletRequest request, HttpServletResponse response) {
		asUser(user, () -> {
			pinCheck.forgetFailures(new UserId(user.userId()));
			return null;
		});
		promote(user, SignInStage.SIGNED_IN, request, response);
	}

	/** Moves the session to a stage, with a new session ID: every gain in power gets one (PRD F2). */
	void promote(SignedInUser user, SignInStage stage, HttpServletRequest request, HttpServletResponse response) {
		UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
				user, null, List.of(new SimpleGrantedAuthority(stage.name())));
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		SecurityContextHolder.setContext(context);
		request.getSession(true);
		request.changeSessionId();
		securityContextRepository.saveContext(context, request, response);
	}

	private static void endSession(HttpServletRequest request) {
		SecurityContextHolder.clearContext();
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
	}

	private static InetAddress clientIp(HttpServletRequest request) {
		try {
			return InetAddress.getByName(request.getRemoteAddr());
		} catch (UnknownHostException e) {
			throw new IllegalStateException("Could not read the client address", e);
		}
	}

	/** A right password, before the session is moved to its stage. */
	private record PendingSignIn(SignedInUser user, SignInStage stage, List<String> methods,
								 @Nullable Instant mfaRequiredBy) {

		SignInResponse withSession(AuthServiceImpl service, HttpServletRequest request, HttpServletResponse response) {
			if (stage == SignInStage.SIGNED_IN) {
				service.finishSignIn(user, request, response);
			} else {
				service.promote(user, stage, request, response);
			}
			return new SignInResponse(stage, methods, mfaRequiredBy);
		}
	}
}
