package ng.ereach.facilityserver.iam.internal;

import ng.ereach.facilityserver.iam.dtos.SignInStage;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.time.Clock;

/** The sign-in side of the facility server: who may call what, how secrets are hashed, and the clock. */
@Configuration
class IamConfiguration {

	private static final String MFA_CODE = SignInStage.MFA_CODE.name();
	private static final String MFA_SETUP = SignInStage.MFA_SETUP.name();
	private static final String SIGNED_IN = SignInStage.SIGNED_IN.name();

	/** The XSRF-TOKEN cookie the desktop app reads and sends back in the X-XSRF-TOKEN header. */
	@Bean
	CsrfTokenRepository csrfTokenRepository() {
		return CookieCsrfTokenRepository.withHttpOnlyFalse();
	}

	/**
	 * Open without sign-in: the "set up a new facility server" path, which closes itself once the first operator is
	 * confirmed (D-031), the CSRF token and the two ways to sign in. A session that has only given its password may
	 * reach just the next step of its stage (D-036) or sign out; everything else needs a finished sign-in, and
	 * /platform also the platform operator flag (D-048). A request with no
	 * session is 401 AUTHENTICATION_REQUIRED, and one at the wrong stage 403 ACCESS_DENIED, both as RFC 9457 problems.
	 */
	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokenRepository,
											PlatformOperatorCheck platformOperatorCheck,
											@Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver)
			throws Exception {
		http.authorizeHttpRequests(requests -> requests
						.requestMatchers("/api/v1/setup/**").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
						.requestMatchers(HttpMethod.POST, "/api/v1/auth/sign-in", "/api/v1/auth/sign-in/mfa",
								"/api/v1/invitations/accept").permitAll()
						.requestMatchers(HttpMethod.POST, "/api/v1/auth/mfa").hasAuthority(MFA_CODE)
						.requestMatchers(HttpMethod.POST, "/api/v1/auth/mfa/setup", "/api/v1/auth/mfa/confirm")
						.hasAnyAuthority(MFA_SETUP, SIGNED_IN)
						.requestMatchers(HttpMethod.GET, "/api/v1/auth/session").authenticated()
						.requestMatchers(HttpMethod.POST, "/api/v1/auth/sign-out").authenticated()
						.requestMatchers(HttpMethod.POST, "/api/v1/auth/select-facility").hasAuthority(SIGNED_IN)
						.requestMatchers("/api/v1/platform/**")
						.access((authentication, _) -> platformOperatorCheck.decide(authentication.get()))
						.anyRequest().hasAuthority(SIGNED_IN))
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint((request, response, exception) ->
								resolver.resolveException(request, response, null, exception))
						.accessDeniedHandler((request, response, exception) ->
								resolver.resolveException(request, response, null, exception)))
				.csrf(csrf -> csrf
						.csrfTokenRepository(csrfTokenRepository)
						.csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable);
		return http.build();
	}

	/** Passwords and PINs are hashed with Argon2id (ADR-007). Needs BouncyCastle on the classpath. */
	@Bean
	PasswordEncoder passwordEncoder() {
		return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
	}

	/** The server's clock is the only clock that orders events (PRD rule 9); tests replace it with a fixed one. */
	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}
}
