package ng.ereach.facilityserver.platform.services;

import ng.ereach.facilityserver.audit.AuditEvent;
import ng.ereach.facilityserver.audit.AuditWriter;
import ng.ereach.facilityserver.platform.dtos.CreateFacilityRequest;
import ng.ereach.facilityserver.platform.dtos.FacilityResponse;
import ng.ereach.facilityserver.platform.entities.Facility;
import ng.ereach.facilityserver.platform.entities.enums.FacilityType;
import ng.ereach.facilityserver.platform.errors.PlatformProblem;
import ng.ereach.facilityserver.platform.repositories.FacilityRepository;
import ng.ereach.shared.errors.EReachException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class FacilityServiceImpl implements FacilityService {

	private final FacilityRepository facilityRepository;
	private final AuditWriter auditWriter;

	FacilityServiceImpl(FacilityRepository facilityRepository, AuditWriter auditWriter) {
		this.facilityRepository = facilityRepository;
		this.auditWriter = auditWriter;
	}

	@Override
	@Transactional
	public FacilityResponse createFacility(CreateFacilityRequest request) {
		Facility facility = new Facility(request.name().trim(), FacilityType.fromType(request.type()),
				request.stateCode(), request.lgaCode(), request.hospitalNumberPrefix());
		facility.setNhfrCode(blankToNull(request.nhfrCode()));
		facility.setStateRegistration(blankToNull(request.stateRegistrationNumber()),
				blankToNull(request.stateRegistrationAgency()));
		facility.setAddress(blankToNull(request.address()));
		facility.setPhoneNumber(blankToNull(request.phoneNumber()));
		try {
			facilityRepository.saveAndFlush(facility);
			auditWriter.record(AuditEvent.done("facility.create", "facility", facility.getId().uuid()));
			return FacilityResponse.fromEntity(facility);
		} catch (DataIntegrityViolationException refused) {
			throw problemFor(refused);
		}
	}

	/** The database decides, so two requests at the same moment cannot both pass a check made in Java. */
	private static RuntimeException problemFor(DataIntegrityViolationException refused) {
		String constraint = refused.getCause() instanceof ConstraintViolationException violation
				? violation.getConstraintName() : null;
		return switch (constraint) {
			case "ux_facility_prefix" -> new EReachException(PlatformProblem.HOSPITAL_PREFIX_TAKEN,
					"Choose another prefix. A prefix is never used again, even after its facility is deleted.", refused);
			case "ux_facility_nhfr_code" -> new EReachException(PlatformProblem.FACILITY_CODE_TAKEN,
					"Check the national facility code; another facility on this server already has it.", refused);
			case "fk_facility_lga" -> new EReachException(PlatformProblem.UNKNOWN_LGA,
					"Choose an LGA from the list of the chosen state.", refused);
			case null, default -> refused;
		};
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}
}
