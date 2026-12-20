package ng.ereach.facilityserver.platform.controllers;

import jakarta.validation.Valid;
import ng.ereach.facilityserver.access.RequiresPermission;
import ng.ereach.facilityserver.platform.dtos.ClinicListResponse;
import ng.ereach.facilityserver.platform.dtos.ClinicResponse;
import ng.ereach.facilityserver.platform.dtos.CreateClinicRequest;
import ng.ereach.facilityserver.platform.services.ClinicService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The clinics of the facility the person is working in (PRD F1). */
@RestController
@RequestMapping("/api/v1/facility/clinics")
class ClinicController {

	private final ClinicService clinicService;

	ClinicController(ClinicService clinicService) {
		this.clinicService = clinicService;
	}

	@PostMapping
	@RequiresPermission("clinic.create")
	@ResponseStatus(HttpStatus.CREATED)
	ClinicResponse createClinic(@Valid @RequestBody CreateClinicRequest request) {
		return clinicService.createClinic(request);
	}

	@GetMapping
	@RequiresPermission("clinic.read")
	ClinicListResponse listClinics() {
		return clinicService.listClinics();
	}
}
