package ng.ereach.facilityserver.platform.services;

import ng.ereach.facilityserver.platform.dtos.CreateFacilityRequest;
import ng.ereach.facilityserver.platform.dtos.FacilityResponse;

/** The facilities of this server (PRD F1). */
public interface FacilityService {

	/** Creates a facility, which has no staff until its first facility admin accepts an invitation. */
	FacilityResponse createFacility(CreateFacilityRequest request);
}
