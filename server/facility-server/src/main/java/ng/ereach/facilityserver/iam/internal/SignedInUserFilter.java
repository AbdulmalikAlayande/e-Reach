package ng.ereach.facilityserver.iam.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.ereach.facilityserver.audit.AuditEvent;
import ng.ereach.facilityserver.audit.AuditWriter;
import ng.ereach.facilityserver.audit.RequestAudit;
import ng.ereach.facilityserver.iam.dtos.SignInStage;
import ng.ereach.facilityserver.iam.errors.IamProblem;
import ng.ereach.facilityserver.iam.services.MembershipService;
import ng.ereach.facilityserver.iam.services.SignedInUser;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.shared.errors.EReachException;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.UserId;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * Runs each request of a finished sign-in as that person, so the database names them as the author of every write
 * (PRD section 8, rules 1 and 19), and inside the facility they chose, so row-level security shows only its rows. It
 * comes after Spring Security. The membership is checked on every request, and a write must name the facility its
 * screen was loaded under, so a tab left on another facility cannot save into this one (D-051). A step that runs as someone else, such as a system actor, binds its own context inside this one.
 */
@Component
@Order(0)
class SignedInUserFilter extends OncePerRequestFilter {

	/** Work that belongs to no facility: signing in, setting up the server, the operator's work and joining. */
	private static final List<String> OUTSIDE_A_FACILITY =
			List.of("/api/v1/auth/", "/api/v1/setup/", "/api/v1/platform/", "/api/v1/invitations/");
	private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");

	private final MembershipService membershipService;
	private final AuditWriter auditWriter;
	private final HandlerExceptionResolver resolver;

	SignedInUserFilter(MembershipService membershipService, AuditWriter auditWriter,
					   @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
		this.membershipService = membershipService;
		this.auditWriter = auditWriter;
		this.resolver = resolver;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof SignedInUser user)) {
			chain.doFilter(request, response);
			return;
		}
		RequestAudit.signIn(user.signInId());
		if (!finished(authentication)) {
			chain.doFilter(request, response);
			return;
		}
		FacilityContext context;
		try {
			context = contextOf(user, request);
		} catch (EReachException refused) {
			resolver.resolveException(request, response, null, refused);
			return;
		}
		try {
			FacilityContext.<Void, Exception>callWithContext(context, () -> {
				chain.doFilter(request, response);
				return null;
			});
		} catch (IOException | ServletException | RuntimeException e) {
			throw e;
		} catch (Exception e) {
			throw new ServletException(e);
		}
	}

	private FacilityContext contextOf(SignedInUser user, HttpServletRequest request) {
		UserId userId = new UserId(user.userId());
		String path = request.getRequestURI().substring(request.getContextPath().length());
		if (OUTSIDE_A_FACILITY.stream().anyMatch(path::startsWith)) {
			return FacilityContext.forUserOnly(userId);
		}
		if (user.facilityId() == null) {
			throw new EReachException(IamProblem.FACILITY_NOT_CHOSEN, "Choose the facility you are working in first.");
		}
		FacilityId facilityId = new FacilityId(user.facilityId());
		if (!READS.contains(request.getMethod())) {
			String loadedUnder = request.getHeader("X-Facility-Context");
			if (loadedUnder == null) {
				throw new EReachException(IamProblem.FACILITY_CONTEXT_MISSING,
						"Send the ID of the facility the screen was loaded under.");
			}
			if (!loadedUnder.equalsIgnoreCase(facilityId.toString())) {
				throw new EReachException(IamProblem.FACILITY_CHANGED,
						"Nothing was saved. This screen belongs to another facility; load it again.");
			}
		}
		if (membershipService.currentFacility(userId, facilityId).isEmpty()) {
			FacilityContext.runWithContext(FacilityContext.forUserOnly(userId), () -> auditWriter.recordAlone(
					AuditEvent.refused("facility.use", "facility", facilityId.uuid(), IamProblem.FACILITY_ACCESS_ENDED.code())));
			throw new EReachException(IamProblem.FACILITY_ACCESS_ENDED,
					"Your membership has ended or is suspended, or the facility is closed. Choose another facility.");
		}
		return FacilityContext.forFacility(facilityId, userId);
	}

	private static boolean finished(Authentication authentication) {
		return authentication.getAuthorities().stream()
				.anyMatch(authority -> SignInStage.SIGNED_IN.name().equals(authority.getAuthority()));
	}
}
