package ng.ereach.facilityserver.platform.dtos;

import ng.ereach.facilityserver.platform.entities.Clinic;

/** What the client sees of a clinic. */
public record ClinicResponse(String id, String code, String name, String status) {

	public static ClinicResponse fromEntity(Clinic clinic) {
		return new ClinicResponse(clinic.getId().toString(), clinic.getCode(), clinic.getName(),
				clinic.getStatus().getStatus());
	}
}
