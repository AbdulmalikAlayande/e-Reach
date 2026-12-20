package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.iam.dtos.FacilityChoice;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.UserId;

import java.util.List;
import java.util.Optional;

/**
 * Where a person can work today: the membership is active, today is within its dates, and the facility is active
 * (PRD F2, D-051).
 */
public interface MembershipService {

	/** Every facility the person can work in, by name. */
	List<FacilityChoice> currentFacilities(UserId userId);

	/** This facility, if the person can work in it now. */
	Optional<FacilityChoice> currentFacility(UserId userId, FacilityId facilityId);
}
