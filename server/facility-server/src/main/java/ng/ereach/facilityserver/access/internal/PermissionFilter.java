package ng.ereach.facilityserver.access.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.ereach.facilityserver.access.RequiresPermission;
import ng.ereach.facilityserver.access.SubjectLookup;
import ng.ereach.facilityserver.audit.AuditEvent;
import ng.ereach.facilityserver.audit.AuditWriter;
import ng.ereach.facilityserver.audit.RequestAudit;
import ng.ereach.shared.errors.CommonProblem;
import ng.ereach.shared.errors.EReachException;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

import java.io.IOException;
import java.util.Set;

/**
 * Asks the policies whether the person may do what the endpoint declares (PRD F3). It runs after the filter that puts
 * the person in their facility, and before the safe retries, so someone who has lost a role is refused before any
 * stored answer is read.
 */
@Component
@Order(5)
class PermissionFilter extends OncePerRequestFilter {

	private final PolicySet policySet;
	private final SubjectLookup subjectLookup;
	private final AuditWriter auditWriter;
	private final RequestMappingHandlerMapping endpoints;
	private final HandlerExceptionResolver resolver;

	PermissionFilter(PolicySet policySet, SubjectLookup subjectLookup, AuditWriter auditWriter,
					 @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping endpoints,
					 @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
		this.policySet = policySet;
		this.subjectLookup = subjectLookup;
		this.auditWriter = auditWriter;
		this.endpoints = endpoints;
		this.resolver = resolver;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		RequiresPermission required = permissionFor(request);
		if (required != null && !allowed(required.value())) {
			resolver.resolveException(request, response, null,
					new EReachException(CommonProblem.ACCESS_DENIED, "Your role does not allow this."));
			return;
		}
		chain.doFilter(request, response);
	}

	/** Every event of this request will carry the decision. A refusal is an event of its own (PRD F4). */
	private boolean allowed(String action) {
		Set<String> roles = subjectLookup.currentRoles();
		PolicySet.Decision decision = policySet.decide(action, roles);
		RequestAudit.decision(new RequestAudit.Decision(roles, decision.policyIds(), policySet.version()));
		if (!decision.allowed()) {
			auditWriter.recordAlone(AuditEvent.refused(action, action.substring(0, action.indexOf('.')), null,
					CommonProblem.ACCESS_DENIED.code()));
		}
		return decision.allowed();
	}

	private @Nullable RequiresPermission permissionFor(HttpServletRequest request) {
		HandlerExecutionChain found;
		try {
			ServletRequestPathUtils.parseAndCache(request);
			found = endpoints.getHandler(request);
		} catch (Exception noEndpointTakesThis) {
			return null; // such as a wrong method or content type, which Spring refuses itself
		}
		return found != null && found.getHandler() instanceof HandlerMethod method
				? method.getMethodAnnotation(RequiresPermission.class) : null;
	}
}
