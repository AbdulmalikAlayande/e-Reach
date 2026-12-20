package ng.ereach.facilityserver.iam.repositories;

import ng.ereach.facilityserver.iam.entities.RoleAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** The live roles held under memberships. */
public interface RoleAssignmentRepository extends JpaRepository<RoleAssignment, UUID> {
}
