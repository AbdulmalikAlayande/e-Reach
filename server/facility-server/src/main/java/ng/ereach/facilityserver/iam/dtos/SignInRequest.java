package ng.ereach.facilityserver.iam.dtos;

import jakarta.validation.constraints.NotBlank;

public record SignInRequest(
		@NotBlank String username,
		@NotBlank String password) {
}
