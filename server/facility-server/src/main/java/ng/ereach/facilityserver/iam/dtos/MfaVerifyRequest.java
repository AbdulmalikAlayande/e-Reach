package ng.ereach.facilityserver.iam.dtos;

import jakarta.validation.constraints.NotBlank;

/** The MFA code sent after a right password, when the session is at the MFA_CODE stage (D-036). */
public record MfaVerifyRequest(@NotBlank String method, @NotBlank String code) {
}
