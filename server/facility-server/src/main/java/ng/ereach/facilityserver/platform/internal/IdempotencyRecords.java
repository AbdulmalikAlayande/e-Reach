package ng.ereach.facilityserver.platform.internal;

import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.shared.errors.CommonProblem;
import ng.ereach.shared.errors.EReachException;
import ng.ereach.shared.id.Ids;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The remembered writes (ADR-010, D-048). Every method runs inside the request's own transaction, for the user and
 * facility of the current {@link FacilityContext}; row-level security hides everyone else's rows.
 */
@Component
class IdempotencyRecords {

	/** How long a key is remembered (PRD section 15). */
	private static final Duration LIFETIME = Duration.ofHours(24);

	/** The answer given the first time. */
	record StoredAnswer(int status, @Nullable String body) {
	}

	private record StoredRequest(String operation, byte[] hash, int status, @Nullable String body) {
	}

	private final JdbcTemplate jdbcTemplate;
	private final Clock clock;
	private final Duration wait;

	IdempotencyRecords(JdbcTemplate jdbcTemplate, Clock clock, @Value("${ereach.idempotency.wait:10s}") Duration wait) {
		this.jdbcTemplate = jdbcTemplate;
		this.clock = clock;
		this.wait = wait;
	}

	/**
	 * Takes the key for this request, or answers what the same request got before. While another transaction holds
	 * the key, PostgreSQL makes the insert wait for it; past the limit the answer is 409.
	 */
	@Nullable StoredAnswer begin(UUID key, String operation, byte[] hash) {
		FacilityContext context = FacilityContext.getCurrent();
		UUID facilityId = context.facilityId() == null ? null : context.facilityId().uuid();
		Instant now = Instant.now(clock);
		int inserted;
		try {
			limitLockWait(wait);
			jdbcTemplate.update("DELETE FROM idempotency_record WHERE expires_at <= ?", Timestamp.from(now));
			inserted = jdbcTemplate.update("""
					INSERT INTO idempotency_record (id, facility_id, user_id, idempotency_key, operation, request_hash, expires_at)
					VALUES (?, ?, ?, ?, ?, ?, ?)
					ON CONFLICT DO NOTHING
					""", Ids.newId(), facilityId, context.userId().uuid(), key, operation, hash,
					Timestamp.from(now.plus(LIFETIME)));
		} catch (DataAccessException failure) {
			if (!isLockTimeout(failure)) {
				throw failure;
			}
			throw new EReachException(CommonProblem.IDEMPOTENCY_REQUEST_IN_PROGRESS,
					"The first copy of this request has not finished. Try again in a moment, with the same key.", failure);
		}
		limitLockWait(Duration.ZERO); // the business work keeps the server's own limits
		return inserted == 1 ? null : answerGivenBefore(key, operation, hash);
	}

	/** Keeps the answer in the key's row, so it commits together with the business change. */
	void complete(UUID key, int status, @Nullable String body) {
		jdbcTemplate.update("UPDATE idempotency_record SET response_status = ?, response_body = ?::jsonb WHERE idempotency_key = ?",
				status, body, key);
	}

	private StoredAnswer answerGivenBefore(UUID key, String operation, byte[] hash) {
		List<StoredRequest> found = jdbcTemplate.query("""
				SELECT operation, request_hash, response_status, response_body::text AS body
				FROM idempotency_record WHERE idempotency_key = ?
				""", (row, _) -> new StoredRequest(row.getString("operation"), row.getBytes("request_hash"),
				row.getInt("response_status"), row.getString("body")), key);
		StoredRequest first = found.getFirst();
		if (!first.operation().equals(operation) || !MessageDigest.isEqual(first.hash(), hash)) {
			throw new EReachException(CommonProblem.IDEMPOTENCY_KEY_REUSED,
					"Make a new key for a new action; keep the old one only to retry the same request.");
		}
		return new StoredAnswer(first.status(), first.body());
	}

	/** Spring has no exception of its own for PostgreSQL's lock_not_available, so the SQL state decides. */
	private static boolean isLockTimeout(DataAccessException failure) {
		return failure.getMostSpecificCause() instanceof SQLException sql && "55P03".equals(sql.getSQLState());
	}

	private void limitLockWait(Duration limit) {
		jdbcTemplate.query("SELECT set_config('lock_timeout', ?, true)", _ -> null, limit.toMillis() + "ms");
	}
}
