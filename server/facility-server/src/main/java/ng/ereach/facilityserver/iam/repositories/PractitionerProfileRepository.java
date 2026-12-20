package ng.ereach.facilityserver.iam.repositories;

import ng.ereach.facilityserver.iam.entities.PractitionerProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PractitionerProfileRepository extends JpaRepository<PractitionerProfile, UUID> {

	/** At most one: no licence is held twice (V3). */
	Optional<PractitionerProfile> findByLicenceBodyAndLicenceNumber(String licenceBody, String licenceNumber);
}
