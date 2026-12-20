package ng.ereach.facilityserver.iam.repositories;

import ng.ereach.facilityserver.iam.entities.FacilityMembership;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.UserId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** The memberships row-level security lets the current facility or the person themselves see. */
public interface FacilityMembershipRepository extends JpaRepository<FacilityMembership, UUID> {

	List<FacilityMembership> findByUserAccountId(UserId userAccountId);

	/** At most one: a person has one live membership at a facility (V3). */
	List<FacilityMembership> findByUserAccountIdAndFacilityId(UserId userAccountId, FacilityId facilityId);
}
