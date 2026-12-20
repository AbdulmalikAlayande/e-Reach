package ng.ereach.facilityserver.platform.dtos;

import ng.ereach.facilityserver.platform.entities.Facility;

import java.time.Instant;

/** What the client sees of a facility. */
public record FacilityResponse(
		String id,
		String name,
		String type,
		String stateCode,
		String lgaCode,
		String nhfrCode,
		String stateRegistrationNumber,
		String stateRegistrationAgency,
		String address,
		String phoneNumber,
		String hospitalNumberPrefix,
		String status,
		Long rowVersion,
		Instant createdAt
) {

	public static FacilityResponse fromEntity(Facility facility) {
		return new FacilityResponse(facility.getId().toString(), facility.getName(), facility.getType().getType(),
				facility.getState(), facility.getLGA(), facility.getNhfrCode(), facility.getStateRegistrationNumber(),
				facility.getStateRegistrationAgency(), facility.getAddress(), facility.getPhoneNumber(),
				facility.getHospitalNumberPrefix(), facility.getStatus().getStatus(), facility.getRowVersion(),
				facility.getCreatedAt());
	}
}
