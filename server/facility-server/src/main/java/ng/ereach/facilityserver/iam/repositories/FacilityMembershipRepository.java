package ng.ereach.facilityserver.iam.repositories;

import ng.ereach.facilityserver.iam.entities.FacilityMembership;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** The memberships row-level security lets the current facility or the person themselves see. */
public interface FacilityMembershipRepository extends JpaRepository<FacilityMembership, UUID> {
}
