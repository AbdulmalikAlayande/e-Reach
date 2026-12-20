package ng.ereach.facilityserver.iam.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** What an invited person types to make their account (PRD F2 step 3). Their name and email come from the invitation. */
public record AcceptInvitationRequest(
		@NotBlank
		String joiningCode,

		@NotBlank
		@Pattern(regexp = "^[A-Za-z0-9._-]{3,40}$", message = "must be 3 to 40 letters, digits, dots, underscores or hyphens")
		String username,

		@NotNull
		@Size(min = 10, message = "must be at least 10 characters")
		String password,

		@NotNull
		@Pattern(regexp = "^[0-9]{4,6}$", message = "must be 4 to 6 digits")
		String pin
) {

	/** Leaves the secrets out, so printing this record by mistake does not reveal them. */
	@Override
	public String toString() {
		return "AcceptInvitationRequest[username=" + username + "]";
	}
}
