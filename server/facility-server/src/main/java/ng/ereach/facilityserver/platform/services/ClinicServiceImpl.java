package ng.ereach.facilityserver.platform.services;

import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.facilityserver.platform.dtos.ClinicListResponse;
import ng.ereach.facilityserver.platform.dtos.ClinicResponse;
import ng.ereach.facilityserver.platform.dtos.CreateClinicRequest;
import ng.ereach.facilityserver.platform.entities.Clinic;
import ng.ereach.facilityserver.platform.entities.enums.ClinicStatus;
import ng.ereach.facilityserver.platform.errors.PlatformProblem;
import ng.ereach.facilityserver.platform.repositories.ClinicRepository;
import ng.ereach.shared.errors.EReachException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ClinicServiceImpl implements ClinicService {

	private final ClinicRepository clinicRepository;

	ClinicServiceImpl(ClinicRepository clinicRepository) {
		this.clinicRepository = clinicRepository;
	}

	@Override
	@Transactional
	public ClinicResponse createClinic(CreateClinicRequest request) {
		Clinic clinic = new Clinic(FacilityContext.getCurrent().facilityId(), request.code(), request.name().trim(),
				ClinicStatus.ACTIVE);
		// The audit event of a new clinic waits for ER-009.
		try {
			return ClinicResponse.fromEntity(clinicRepository.saveAndFlush(clinic));
		} catch (DataIntegrityViolationException refused) {
			// The database decides, so two requests at the same moment cannot both get the code.
			if (refused.getCause() instanceof ConstraintViolationException violation
					&& "ux_clinic_code".equals(violation.getConstraintName())) {
				throw new EReachException(PlatformProblem.CLINIC_CODE_TAKEN, "Choose another code.", refused);
			}
			throw refused;
		}
	}

	@Override
	@Transactional(readOnly = true)
	public ClinicListResponse listClinics() {
		return new ClinicListResponse(clinicRepository.findAllByOrderByNameAscCodeAsc().stream()
				.map(ClinicResponse::fromEntity).toList(), null);
	}
}
