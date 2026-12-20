package ng.ereach.facilityserver.platform.services;

import ng.ereach.facilityserver.platform.dtos.ClinicListResponse;
import ng.ereach.facilityserver.platform.dtos.ClinicResponse;
import ng.ereach.facilityserver.platform.dtos.CreateClinicRequest;

/** The clinics of the facility the person is working in (PRD F1, D-054). */
public interface ClinicService {

	/** Adds an active clinic. Its code is unique within the facility. */
	ClinicResponse createClinic(CreateClinicRequest request);

	/** Every clinic, active or not, by name. */
	ClinicListResponse listClinics();
}
