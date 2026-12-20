package ng.ereach.facilityserver.iam.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** What a signed-in person types to join another facility on this server (PRD F2 step 3). */
public record JoinFacilityRequest(
		@NotBlank
		String joiningCode,

		@NotNull
		@Pattern(regexp = "^[0-9]{4,6}$", message = "must be 4 to 6 digits")
		String pin
) {

	/** Leaves the secrets out, so printing this record by mistake does not reveal them. */
	@Override
	public String toString() {
		return "JoinFacilityRequest[]";
	}
}
