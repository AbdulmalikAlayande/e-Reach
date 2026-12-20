package ng.ereach.facilityserver.platform.controllers;

import jakarta.validation.Valid;
import ng.ereach.facilityserver.access.RequiresPermission;
import ng.ereach.facilityserver.platform.dtos.CreateFacilityRequest;
import ng.ereach.facilityserver.platform.dtos.FacilityResponse;
import ng.ereach.facilityserver.platform.services.FacilityService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The platform operator's work on facilities (PRD F1). Only an operator may use it. */
@RestController
@RequestMapping("/api/v1/platform/facilities")
class PlatformFacilityController {

	private final FacilityService facilityService;

	PlatformFacilityController(FacilityService facilityService) {
		this.facilityService = facilityService;
	}

	@PostMapping
	@RequiresPermission("facility.create")
	@ResponseStatus(HttpStatus.CREATED)
	FacilityResponse createFacility(@Valid @RequestBody CreateFacilityRequest request) {
		return facilityService.createFacility(request);
	}
}
