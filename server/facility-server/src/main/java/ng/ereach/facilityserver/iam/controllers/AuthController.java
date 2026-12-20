package ng.ereach.facilityserver.iam.controllers;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import ng.ereach.facilityserver.iam.dtos.JoinFacilityRequest;
import ng.ereach.facilityserver.iam.dtos.MfaConfirmRequest;
import ng.ereach.facilityserver.iam.dtos.MfaResponse;
import ng.ereach.facilityserver.iam.dtos.MfaSetupRequest;
import ng.ereach.facilityserver.iam.dtos.MfaVerifyRequest;
import ng.ereach.facilityserver.iam.dtos.SelectFacilityRequest;
import ng.ereach.facilityserver.iam.dtos.SessionResponse;
import ng.ereach.facilityserver.iam.dtos.SignInRequest;
import ng.ereach.facilityserver.iam.dtos.SignInResponse;
import ng.ereach.facilityserver.iam.dtos.SignInWithMfaRequest;
import ng.ereach.facilityserver.iam.services.AuthService;
import ng.ereach.shared.id.FacilityId;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-in and MFA (D-035, D-036). Which stage may call which endpoint is set in {@code IamConfiguration}. Answers
 * can hold secrets (the QR image and the manual key) or say who is signed in, so none may be cached.
 */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

	private final AuthService authService;
	private final CsrfTokenRepository csrfTokenRepository;

	AuthController(AuthService authService, CsrfTokenRepository csrfTokenRepository) {
		this.authService = authService;
		this.csrfTokenRepository = csrfTokenRepository;
	}

	/** Sets the XSRF-TOKEN cookie the desktop app sends back with every write. */
	@GetMapping("/csrf")
	ResponseEntity<Void> csrfToken(HttpServletRequest request, HttpServletResponse response) {
		CsrfToken token = csrfTokenRepository.generateToken(request);
		csrfTokenRepository.saveToken(token, request, response);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@PostMapping("/sign-in")
	ResponseEntity<SignInResponse> signIn(@Valid @RequestBody SignInRequest request,
										  HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(authService.signIn(request, servletRequest, servletResponse));
	}

	@PostMapping("/sign-in/mfa")
	ResponseEntity<SignInResponse> signInWithMfa(@Valid @RequestBody SignInWithMfaRequest request,
												 HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(authService.signInWithMfa(request, servletRequest, servletResponse));
	}

	@PostMapping("/mfa")
	ResponseEntity<SignInResponse> verifyMfa(@Valid @RequestBody MfaVerifyRequest request,
											 HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(authService.verifyMfa(request, servletRequest, servletResponse));
	}

	@PostMapping("/mfa/setup")
	ResponseEntity<MfaResponse> startMfaSetup(@Valid @RequestBody MfaSetupRequest request) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(authService.startMfaSetup(request.method()));
	}

	@PostMapping("/mfa/confirm")
	ResponseEntity<MfaResponse> confirmMfa(@Valid @RequestBody MfaConfirmRequest request,
										   HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(authService.confirmMfaSetup(request.method(), request.code(), servletRequest, servletResponse));
	}

	@PostMapping("/select-facility")
	ResponseEntity<SessionResponse> selectFacility(@Valid @RequestBody SelectFacilityRequest request,
												   HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(authService.selectFacility(new FacilityId(request.facilityId()), servletRequest, servletResponse));
	}

	/** The joining code is the permission, as it is for a new person. */
	@PostMapping("/join-facility")
	ResponseEntity<SessionResponse> joinFacility(@Valid @RequestBody JoinFacilityRequest request,
												 HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(authService.joinFacility(request, servletRequest, servletResponse));
	}

	@PostMapping("/sign-out")
	ResponseEntity<Void> signOut(HttpServletRequest servletRequest) {
		authService.signOut(servletRequest);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@GetMapping("/session")
	ResponseEntity<SessionResponse> session() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(authService.currentSession());
	}
}
