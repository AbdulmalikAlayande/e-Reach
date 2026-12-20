package ng.ereach.facilityserver.platform.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A clinic the facility admin adds, such as GOPD, General Outpatient (PRD F1 step 3). */
public record CreateClinicRequest(
		@NotNull
		@Pattern(regexp = "^[A-Z0-9_]{2,20}$", message = "must be 2 to 20 capital letters, digits or underscores")
		String code,

		@NotBlank
		@Size(max = 255)
		String name
) {
}
