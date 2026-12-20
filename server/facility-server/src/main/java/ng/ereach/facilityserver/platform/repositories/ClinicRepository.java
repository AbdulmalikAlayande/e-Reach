package ng.ereach.facilityserver.platform.repositories;

import ng.ereach.facilityserver.platform.entities.Clinic;
import ng.ereach.shared.id.ClinicId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** The clinics of the current facility; row-level security hides every other facility's. */
public interface ClinicRepository extends JpaRepository<Clinic, ClinicId> {

	List<Clinic> findAllByOrderByNameAscCodeAsc();
}
