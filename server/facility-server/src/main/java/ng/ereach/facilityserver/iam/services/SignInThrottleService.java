package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.iam.entities.SignInThrottle;
import ng.ereach.facilityserver.iam.repositories.SignInThrottleRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

/**
 * The backoff per username and PC. Two limits share one row and one schedule: password failures, which also
 * count wrong MFA codes after a right password (D-035, D-036), and the password-plus-MFA way past a backoff
 * (item 6, D-036). Both start over after 15 minutes without a failure (D-045). Neither ever locks the account. Every method runs inside the caller's
 * transaction, and the check, the attempt and its result must share one, because the check takes the lock.
 */
@Service
class SignInThrottleService {

	/** The delay stops growing here, and the code step ends its session. */
	static final int MAX_FAILURES = 5;
	static final Duration QUIET_PERIOD = Duration.ofMinutes(15);
	static final Duration FIRST_DELAY = Duration.ofSeconds(15);

	private final SignInThrottleRepository repository;
	private final JdbcTemplate jdbcTemplate;
	private final Clock clock;

	SignInThrottleService(SignInThrottleRepository repository, JdbcTemplate jdbcTemplate, Clock clock) {
		this.repository = repository;
		this.jdbcTemplate = jdbcTemplate;
		this.clock = clock;
	}

	String normalizeUsername(String username) {
		return username.toLowerCase(Locale.ROOT);
	}

	// ------------------------------------------------------------------ password (and wrong codes after it)

	void checkPasswordAllowed(String username, InetAddress clientIp) {
		lock(username, clientIp);
		currentThrottle(username, clientIp).ifPresent(throttle -> refuseDuring(throttle.getBlockedUntil()));
	}

	/** Records the failure and answers how many there are now, so the caller can end a session at the fifth. */
	int recordPasswordFailure(String username, InetAddress clientIp) {
		SignInThrottle throttle = findOrNew(username, clientIp);
		Instant now = Instant.now(clock);
		int count = throttle.getFailedCount() + 1;
		Instant firstFailure = throttle.getFirstFailedAt() == null ? now : throttle.getFirstFailedAt();
		throttle.recordPasswordFailure(count, firstFailure, now, now.plus(delayFor(count)));
		repository.save(throttle);
		return count;
	}

	// ------------------------------------------------------------------ password plus MFA together (item 6)

	void checkMfaAllowed(String username, InetAddress clientIp) {
		lock(username, clientIp);
		currentThrottle(username, clientIp).ifPresent(throttle -> refuseDuring(throttle.getMfaBlockedUntil()));
	}

	void recordMfaFailure(String username, InetAddress clientIp) {
		SignInThrottle throttle = findOrNew(username, clientIp);
		Instant now = Instant.now(clock);
		int count = throttle.getMfaFailedCount() + 1;
		Instant firstFailure = throttle.getMfaFirstFailedAt() == null ? now : throttle.getMfaFirstFailedAt();
		throttle.recordMfaFailure(count, firstFailure, now, now.plus(delayFor(count)));
		repository.save(throttle);
	}

	// ------------------------------------------------------------------ both

	/** A finished sign-in removes the row, so both limits start over. */
	void resetFailures(String username, InetAddress clientIp) {
		repository.deleteByUsernameAndClientIp(normalizeUsername(username), clientIp);
	}

	/**
	 * Attempts for one username and PC run one at a time until the caller's transaction ends, so those sent together
	 * cannot all pass the check before a failure is recorded. The row alone cannot be the lock: before the first
	 * failure there is none.
	 */
	private void lock(String username, InetAddress clientIp) {
		jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", _ -> null,
				"sign-in|" + normalizeUsername(username) + "|" + clientIp.getHostAddress());
	}

	private SignInThrottle findOrNew(String username, InetAddress clientIp) {
		return currentThrottle(username, clientIp)
				.orElseGet(() -> new SignInThrottle(normalizeUsername(username), clientIp));
	}

	/** The locked row, with both counts started over when neither kind has failed for the quiet period (D-045). */
	private Optional<SignInThrottle> currentThrottle(String username, InetAddress clientIp) {
		Optional<SignInThrottle> found = repository.findForUpdate(normalizeUsername(username), clientIp);
		found.filter(throttle -> quietPeriodHasPassed(throttle.getLastFailedAt())).ifPresent(throttle -> {
			throttle.resetPasswordFailures();
			throttle.resetMfaFailures();
			repository.save(throttle);
		});
		return found;
	}

	private boolean quietPeriodHasPassed(@Nullable Instant lastFailedAt) {
		return lastFailedAt != null && !Instant.now(clock).isBefore(lastFailedAt.plus(QUIET_PERIOD));
	}

	/** Only a running delay refuses an attempt; once it ends, even after five failures, the attempt is checked. */
	private void refuseDuring(@Nullable Instant blockedUntil) {
		if (blockedUntil != null && blockedUntil.isAfter(Instant.now(clock))) {
			throw new ThrottledSignInException();
		}
	}

	/** 15, 30, 60, 120 and 240 seconds for failures one to five, and 240 for every later one. */
	private static Duration delayFor(int failureNumber) {
		return FIRST_DELAY.multipliedBy(1L << (Math.min(failureNumber, MAX_FAILURES) - 1));
	}

	static final class ThrottledSignInException extends RuntimeException {
	}
}
