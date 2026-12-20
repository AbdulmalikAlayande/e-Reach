package ng.ereach.facilityserver.iam.dtos;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

/** The person invited as a facility's first facility admin (PRD F1 step 2, D-050). */
public record InviteFirstAdminRequest(
		@NotBlank
		String fullName,

		@NotBlank
		@Pattern(regexp = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", message = "must be an email address")
		String email,

		/* Optional; international form. */
		@Pattern(regexp = "^\\+[1-9][0-9]{6,14}$", message = "must be in international form, such as +2348031234567")
		String phone,

		String department,

		/* The first and last day of the membership; no last day means it stays open. */
		@NotNull
		LocalDate validFrom,
		LocalDate validTo
) {

	@AssertTrue(message = "must not end before it starts")
	public boolean isValidPeriod() {
		return validFrom == null || validTo == null || !validTo.isBefore(validFrom);
	}
}
