package ng.ereach.facilityserver.iam.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.ereach.facilityserver.iam.dtos.SignInStage;
import ng.ereach.facilityserver.iam.services.SignedInUser;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.shared.id.UserId;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Runs each request of a finished sign-in as that person, so the database names them as the author of every write
 * (PRD section 8, rules 1 and 19). It comes after Spring Security. The facility stays empty until facility selection
 * is built (item 18). A step that runs as someone else, such as a system actor, binds its own context inside this one.
 */
@Component
@Order(0)
class SignedInUserFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof SignedInUser user) || !finished(authentication)) {
			chain.doFilter(request, response);
			return;
		}
		try {
			FacilityContext.<Void, Exception>callWithContext(FacilityContext.forUserOnly(new UserId(user.userId())), () -> {
				chain.doFilter(request, response);
				return null;
			});
		} catch (IOException | ServletException | RuntimeException e) {
			throw e;
		} catch (Exception e) {
			throw new ServletException(e);
		}
	}

	private static boolean finished(Authentication authentication) {
		return authentication.getAuthorities().stream()
				.anyMatch(authority -> SignInStage.SIGNED_IN.name().equals(authority.getAuthority()));
	}
}
