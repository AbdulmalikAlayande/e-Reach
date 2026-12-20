package ng.ereach.facilityserver.iam.repositories;

import ng.ereach.facilityserver.iam.entities.RoleAssignment;
import ng.ereach.facilityserver.iam.entities.enums.StaffRole;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.UserId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/** The live roles held under memberships. */
public interface RoleAssignmentRepository extends JpaRepository<RoleAssignment, UUID> {

	List<RoleAssignment> findByMembershipId(UUID membershipId);

	/** The roles a person holds at a facility. Whether their membership is current is checked before this. */
	@Query("""
			SELECT r.role FROM RoleAssignment r JOIN FacilityMembership m ON m.id = r.membershipId
			WHERE m.facilityId = :facilityId AND m.userAccountId = :userId
			""")
	List<StaffRole> findRoles(@Param("facilityId") FacilityId facilityId, @Param("userId") UserId userId);
}
