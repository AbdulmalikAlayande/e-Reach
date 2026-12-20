package ng.ereach.facilityserver.platform.dtos;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A new facility (PRD F1). A blank optional field counts as left out. */
public record CreateFacilityRequest(
		@NotBlank
		@Size(max = 255)
		String name,

		@NotNull
		@Pattern(regexp = "phc|clinic|secondary|tertiary", message = "must be phc, clinic, secondary or tertiary")
		String type,

		@NotBlank
		String stateCode,

		@NotBlank
		String lgaCode,

		/* From the Nigeria Health Facility Registry; kept as written, with no format check. */
		String nhfrCode,

		/* The number and the agency that issued it, such as HEFAMAA in Lagos: both or neither. */
		String stateRegistrationNumber,
		String stateRegistrationAgency,

		@Size(max = 255)
		String address,

		@Size(max = 20)
		String phoneNumber,

		@NotNull
		@Pattern(regexp = "[A-Z]{2,6}", message = "must be 2 to 6 capital letters")
		String hospitalNumberPrefix
) {

	@AssertTrue(message = "needs both the number and the agency that issued it")
	public boolean isStateRegistration() {
		return isBlank(stateRegistrationNumber) == isBlank(stateRegistrationAgency);
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
