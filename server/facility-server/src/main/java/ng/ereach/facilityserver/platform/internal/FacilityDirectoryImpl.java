package ng.ereach.facilityserver.platform.internal;

import ng.ereach.facilityserver.platform.FacilityDirectory;
import ng.ereach.facilityserver.platform.entities.Facility;
import ng.ereach.facilityserver.platform.entities.enums.FacilityStatus;
import ng.ereach.facilityserver.platform.repositories.FacilityRepository;
import ng.ereach.shared.id.FacilityId;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
class FacilityDirectoryImpl implements FacilityDirectory {

	private final FacilityRepository facilityRepository;

	FacilityDirectoryImpl(FacilityRepository facilityRepository) {
		this.facilityRepository = facilityRepository;
	}

	@Override
	public Optional<String> findActiveName(FacilityId facilityId) {
		return facilityRepository.findById(facilityId)
				.filter(facility -> facility.getStatus() == FacilityStatus.ACTIVE)
				.map(Facility::getName);
	}
}
