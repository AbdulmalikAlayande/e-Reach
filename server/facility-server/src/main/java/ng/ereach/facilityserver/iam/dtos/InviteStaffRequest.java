package ng.ereach.facilityserver.iam.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import ng.ereach.facilityserver.iam.entities.enums.Cadre;
import ng.ereach.facilityserver.iam.entities.enums.StaffRole;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/** A person the facility admin invites, with their roles and, for a clinician, their licence (PRD F2, D-052). */
public record InviteStaffRequest(
		@NotBlank
		String fullName,

		@NotBlank
		@Pattern(regexp = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", message = "must be an email address")
		String email,

		/* Optional; international form. */
		@Pattern(regexp = "^\\+[1-9][0-9]{6,14}$", message = "must be in international form, such as +2348031234567")
		String phone,

		String department,

		@NotNull
		LocalDate validFrom,
		LocalDate validTo,

		/* Role codes of PRD section 4. */
		@NotEmpty
		List<String> roles,

		@Valid
		Licence licence
) {

	/** The licensing body follows from the cadre, so nobody types it. */
	public record Licence(
			@NotNull
			@Pattern(regexp = "doctor|nurse|midwife|pharmacist|pharmacy_technician|medical_laboratory_scientist"
					+ "|medical_laboratory_technician", message = "must be a licensed cadre")
			String cadre,

			@NotBlank
			String licenceNumber,

			String specialty
	) {
	}

	@AssertTrue(message = "must not end before it starts")
	public boolean isValidPeriod() {
		return validFrom == null || validTo == null || !validTo.isBefore(validFrom);
	}

	@AssertTrue(message = "must all be roles of e-Reach")
	public boolean isKnownRoles() {
		return roles == null || roles.stream().allMatch(InviteStaffRequest::isRole);
	}

	/** Each clinical role needs a licence that qualifies for it, and nobody else has one. */
	@AssertTrue(message = "must match the roles: a clinical role needs the licence of its profession, other roles need none")
	public boolean isLicenceForRoles() {
		if (roles == null || !isKnownRoles()) {
			return true; // reported already
		}
		List<StaffRole> clinical = roles.stream().map(StaffRole::fromCode).filter(StaffRole::isClinical).toList();
		if (licence == null) {
			return clinical.isEmpty();
		}
		return Arrays.stream(Cadre.values()).filter(cadre -> cadre.getCode().equals(licence.cadre())).findFirst()
				.map(cadre -> !clinical.isEmpty() && clinical.stream().allMatch(role -> role == cadre.getRole()))
				.orElse(true); // an unknown cadre is reported already
	}

	private static boolean isRole(String code) {
		return Arrays.stream(StaffRole.values()).anyMatch(role -> role.getCode().equals(code));
	}
}
