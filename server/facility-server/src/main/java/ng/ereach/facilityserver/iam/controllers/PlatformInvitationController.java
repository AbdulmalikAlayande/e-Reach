package ng.ereach.facilityserver.iam.controllers;

import jakarta.validation.Valid;
import ng.ereach.facilityserver.access.RequiresPermission;
import ng.ereach.facilityserver.iam.dtos.InvitationResponse;
import ng.ereach.facilityserver.iam.dtos.InviteFirstAdminRequest;
import ng.ereach.facilityserver.iam.services.InvitationService;
import ng.ereach.shared.id.FacilityId;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The platform operator's invitation of a facility's first admin (PRD F1 step 2). Only an operator may use it. */
@RestController
@RequestMapping("/api/v1/platform/facilities/{facilityId}/invitations")
class PlatformInvitationController {

	private final InvitationService invitationService;

	PlatformInvitationController(InvitationService invitationService) {
		this.invitationService = invitationService;
	}

	@PostMapping
	@RequiresPermission("facility.invite_first_admin")
	ResponseEntity<InvitationResponse> inviteFirstAdmin(@PathVariable UUID facilityId,
														 @Valid @RequestBody InviteFirstAdminRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(invitationService.inviteFirstAdmin(new FacilityId(facilityId), request));
	}
}
