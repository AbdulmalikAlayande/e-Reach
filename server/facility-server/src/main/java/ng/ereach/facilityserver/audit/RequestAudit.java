package ng.ereach.facilityserver.audit;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collection;
import java.util.UUID;

/** What the audit events of one request share. Work that no request started, such as a job, has none of it. */
public final class RequestAudit {

	private static final String SIGN_IN = RequestAudit.class.getName() + ".signIn";
	private static final String DECISION = RequestAudit.class.getName() + ".decision";

	/** What the policies said, and the roles they looked at. */
	public record Decision(Collection<String> roles, Collection<String> policyIds, String policyVersion) {
	}

	private RequestAudit() {
	}

	/** Names the sign-in this request belongs to. */
	public static void signIn(@Nullable UUID signInId) {
		set(SIGN_IN, signInId);
	}

	public static void decision(Decision decision) {
		set(DECISION, decision);
	}

	public static @Nullable UUID signIn() {
		return (UUID) get(SIGN_IN);
	}

	public static @Nullable Decision decision() {
		return (Decision) get(DECISION);
	}

	/** Where the request came from, without the interface name an IPv6 address may carry. */
	public static @Nullable String clientIp() {
		HttpServletRequest request = request();
		return request == null ? null : request.getRemoteAddr().replaceFirst("%.*", "");
	}

	private static void set(String name, @Nullable Object value) {
		HttpServletRequest request = request();
		if (request != null) {
			request.setAttribute(name, value);
		}
	}

	private static @Nullable Object get(String name) {
		HttpServletRequest request = request();
		return request == null ? null : request.getAttribute(name);
	}

	private static @Nullable HttpServletRequest request() {
		return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
				? attributes.getRequest() : null;
	}
}
