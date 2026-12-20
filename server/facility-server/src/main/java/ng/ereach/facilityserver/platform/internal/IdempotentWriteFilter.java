package ng.ereach.facilityserver.platform.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import ng.ereach.facilityserver.platform.internal.IdempotencyRecords.StoredAnswer;
import ng.ereach.shared.errors.CommonProblem;
import ng.ereach.shared.errors.EReachException;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Set;
import java.util.UUID;

/**
 * Applies a write once, however often it is sent (PRD section 8, rule 5; ADR-010; D-048). The key, the business
 * change and the stored answer share one transaction, which the services join. It runs after Spring Security, so a
 * person who may no longer do the action is refused before any stored answer is read, and after the filter that binds
 * the signed-in user. Only a successful answer is kept; anything else rolls everything back.
 */
@Component
@Order(10)
class IdempotentWriteFilter extends OncePerRequestFilter {

	private static final Set<String> METHODS = Set.of("POST", "PATCH");

	private final IdempotencyRecords records;
	private final TransactionTemplate transaction;
	private final HandlerExceptionResolver resolver;

	IdempotentWriteFilter(IdempotencyRecords records, TransactionTemplate transaction,
						  @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
		this.records = records;
		this.transaction = transaction;
		this.resolver = resolver;
	}

	/**
	 * Nobody is signed in yet under /auth and /setup or when accepting an invitation, and their answers can hold
	 * secrets that must not be stored. A new invitation's answer holds its joining code; it replaces the one before, so
	 * sending it twice is harmless (D-050).
	 */
	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		String path = request.getRequestURI().substring(request.getContextPath().length());
		return !METHODS.contains(request.getMethod()) || !path.startsWith("/api/v1/")
				|| path.startsWith("/api/v1/auth/") || path.startsWith("/api/v1/setup/")
				|| path.endsWith("/invitations") || path.equals("/api/v1/invitations/accept");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		ContentCachingResponseWrapper answer = new ContentCachingResponseWrapper(response);
		byte[] body = request.getInputStream().readAllBytes();
		StoredAnswer givenBefore;
		try {
			UUID key = keyOf(request);
			String operation = request.getMethod() + " " + request.getRequestURI();
			byte[] hash = hash(operation, request.getQueryString(), body);
			givenBefore = transaction.execute(status -> {
				StoredAnswer stored = records.begin(key, operation, hash);
				if (stored != null) {
					return stored;
				}
				proceed(chain, new RepeatableRequest(request, body), answer);
				if (HttpStatus.valueOf(answer.getStatus()).is2xxSuccessful()) {
					records.complete(key, answer.getStatus(), bodyOf(answer));
				} else {
					status.setRollbackOnly();
				}
				return null;
			});
		} catch (FilterFailure failure) {
			failure.rethrow();
			return;
		} catch (RuntimeException failure) {
			// Nothing has been sent yet: the answer is still in the buffer, and its change was rolled back.
			answer.resetBuffer();
			if (resolver.resolveException(request, response, null, failure) == null) {
				throw failure;
			}
			return;
		}

		if (givenBefore == null) {
			answer.copyBodyToResponse();
		} else {
			replay(givenBefore, response);
		}
	}

	private static UUID keyOf(HttpServletRequest request) {
		String header = request.getHeader("Idempotency-Key");
		if (header != null && header.length() == 36) {
			try {
				return UUID.fromString(header);
			} catch (IllegalArgumentException notAUuid) {
				// Refused below.
			}
		}
		throw new EReachException(CommonProblem.IDEMPOTENCY_KEY_MISSING,
				"Send an Idempotency-Key header holding a UUID made when the user acted.");
	}

	private static byte[] hash(String operation, @Nullable String query, byte[] body) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			digest.update((operation + "?" + (query == null ? "" : query) + "\n").getBytes(StandardCharsets.UTF_8));
			return digest.digest(body);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("Every Java runtime has SHA-256", e);
		}
	}

	private static @Nullable String bodyOf(ContentCachingResponseWrapper answer) {
		byte[] content = answer.getContentAsByteArray();
		return content.length == 0 ? null : new String(content, StandardCharsets.UTF_8);
	}

	private static void replay(StoredAnswer stored, HttpServletResponse response) throws IOException {
		response.setStatus(stored.status());
		response.setHeader("Idempotent-Replayed", "true");
		if (stored.body() != null) {
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			response.getOutputStream().write(stored.body().getBytes(StandardCharsets.UTF_8));
		}
	}

	/** Carries a checked exception out of the transaction, which rolls back. */
	private static void proceed(FilterChain chain, HttpServletRequest request, HttpServletResponse response) {
		try {
			chain.doFilter(request, response);
		} catch (IOException | ServletException e) {
			throw new FilterFailure(e);
		}
	}

	private static final class FilterFailure extends RuntimeException {

		FilterFailure(Exception cause) {
			super(cause);
		}

		void rethrow() throws IOException, ServletException {
			if (getCause() instanceof IOException io) {
				throw io;
			}
			throw (ServletException) getCause();
		}
	}

	/** The body was read to compare it, so the controller reads it from memory. */
	private static final class RepeatableRequest extends HttpServletRequestWrapper {

		private final byte[] body;

		RepeatableRequest(HttpServletRequest request, byte[] body) {
			super(request);
			this.body = body;
		}

		@Override
		public ServletInputStream getInputStream() {
			ByteArrayInputStream source = new ByteArrayInputStream(body);
			return new ServletInputStream() {
				@Override public int read() { return source.read(); }
				@Override public int read(byte[] target, int offset, int length) { return source.read(target, offset, length); }
				@Override public boolean isFinished() { return source.available() == 0; }
				@Override public boolean isReady() { return true; }
				@Override public void setReadListener(ReadListener listener) {
					throw new UnsupportedOperationException("The body is already in memory");
				}
			};
		}

		@Override
		public BufferedReader getReader() {
			return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
		}
	}
}
