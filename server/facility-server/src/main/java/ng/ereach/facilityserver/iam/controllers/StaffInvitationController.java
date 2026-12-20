package ng.ereach.facilityserver.iam.controllers;

import jakarta.validation.Valid;
import ng.ereach.facilityserver.access.RequiresPermission;
import ng.ereach.facilityserver.iam.dtos.InvitationResponse;
import ng.ereach.facilityserver.iam.dtos.InviteStaffRequest;
import ng.ereach.facilityserver.iam.services.InvitationService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Invitations to the facility the facility admin is working in (PRD F2 step 1). */
@RestController
@RequestMapping("/api/v1/facility/invitations")
class StaffInvitationController {

	private final InvitationService invitationService;

	StaffInvitationController(InvitationService invitationService) {
		this.invitationService = invitationService;
	}

	@PostMapping
	@RequiresPermission("invitation.create")
	ResponseEntity<InvitationResponse> inviteStaff(@Valid @RequestBody InviteStaffRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(invitationService.inviteStaff(request));
	}
}
