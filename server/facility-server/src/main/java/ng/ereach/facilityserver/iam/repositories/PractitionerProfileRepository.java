package ng.ereach.facilityserver.iam.repositories;

import ng.ereach.facilityserver.iam.entities.PractitionerProfile;
import ng.ereach.shared.id.UserId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PractitionerProfileRepository extends JpaRepository<PractitionerProfile, UUID> {

	/** At most one: a person has one live profile (V3). */
	Optional<PractitionerProfile> findByUserAccountId(UserId userAccountId);

	/** At most one: no licence is held twice (V3). */
	Optional<PractitionerProfile> findByLicenceBodyAndLicenceNumber(String licenceBody, String licenceNumber);
}
