package ng.ereach.facilityserver.iam.dtos;

import jakarta.validation.constraints.NotBlank;

/** The password and an MFA code in one request: the way past a backoff on one's own PC (item 6, D-036). */
public record SignInWithMfaRequest(
		@NotBlank String username,
		@NotBlank String password,
		@NotBlank String method,
		@NotBlank String code) {
}
