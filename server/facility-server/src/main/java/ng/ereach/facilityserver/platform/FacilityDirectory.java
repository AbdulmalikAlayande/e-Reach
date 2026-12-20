package ng.ereach.facilityserver.platform;

import ng.ereach.shared.id.FacilityId;

import java.util.Optional;

/** What other modules may ask about the facilities of this server. */
public interface FacilityDirectory {

	/** The name of an active facility; empty when it is unknown, deleted or deactivated. */
	Optional<String> findActiveName(FacilityId facilityId);
}
