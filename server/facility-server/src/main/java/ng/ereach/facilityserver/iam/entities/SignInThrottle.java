package ng.ereach.facilityserver.iam.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import ng.ereach.shared.id.Ids;

import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;

/**
 * Global pre-authentication state. This table deliberately has no facility,
 * authorship, RLS, or soft-delete concerns.
 *
 * <p>Two limits live in one row: password failures ({@code failed_count}, {@code first_failed_at},
 * {@code blocked_until}, D-035) and failures of the password-plus-MFA way past a backoff
 * ({@code mfa_failed_count}, {@code mfa_first_failed_at}, {@code mfa_blocked_until}, D-036).
 */
@Entity
@Table(name = "sign_in_throttle")
public class SignInThrottle {

	@Id
	private UUID id;

	@Column(nullable = false)
	private String username;

	@Column(name = "client_ip", nullable = false)
	private InetAddress clientIp;

	@Column(nullable = false)
	private int failedCount;

	private Instant firstFailedAt;
	private Instant lastFailedAt;
	private Instant blockedUntil;
	private int mfaFailedCount;
	private Instant mfaFirstFailedAt;
	private Instant mfaBlockedUntil;

	protected SignInThrottle() {
	}

	public SignInThrottle(String username, InetAddress clientIp) {
		this.id = Ids.newId();
		this.username = username;
		this.clientIp = clientIp;
	}

	public int getFailedCount() {
		return failedCount;
	}

	public Instant getFirstFailedAt() {
		return firstFailedAt;
	}

	/** The last failure of either kind; both counts start over once it is long enough ago (D-045). */
	public Instant getLastFailedAt() {
		return lastFailedAt;
	}

	public Instant getBlockedUntil() {
		return blockedUntil;
	}

	public int getMfaFailedCount() {
		return mfaFailedCount;
	}

	public Instant getMfaFirstFailedAt() {
		return mfaFirstFailedAt;
	}

	public Instant getMfaBlockedUntil() {
		return mfaBlockedUntil;
	}

	public void recordPasswordFailure(int count, Instant firstFailure, Instant now, Instant blockedUntil) {
		this.failedCount = count;
		this.firstFailedAt = firstFailure;
		this.lastFailedAt = now;
		this.blockedUntil = blockedUntil;
	}

	public void resetPasswordFailures() {
		this.failedCount = 0;
		this.firstFailedAt = null;
		this.lastFailedAt = null;
		this.blockedUntil = null;
	}

	public void recordMfaFailure(int count, Instant firstFailure, Instant now, Instant blockedUntil) {
		this.mfaFailedCount = count;
		this.mfaFirstFailedAt = firstFailure;
		this.lastFailedAt = now;
		this.mfaBlockedUntil = blockedUntil;
	}

	public void resetMfaFailures() {
		this.mfaFailedCount = 0;
		this.mfaFirstFailedAt = null;
		this.mfaBlockedUntil = null;
	}
}
