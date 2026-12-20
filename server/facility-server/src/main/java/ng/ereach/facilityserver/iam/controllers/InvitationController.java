package ng.ereach.facilityserver.iam.controllers;

import jakarta.validation.Valid;
import ng.ereach.facilityserver.iam.dtos.AcceptInvitationRequest;
import ng.ereach.facilityserver.iam.dtos.UserAccountResponse;
import ng.ereach.facilityserver.iam.services.InvitationService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Where a person with a joining code makes their account. Open without sign-in; the code is the permission (D-010). */
@RestController
@RequestMapping("/api/v1/invitations")
class InvitationController {

	private final InvitationService invitationService;

	InvitationController(InvitationService invitationService) {
		this.invitationService = invitationService;
	}

	@PostMapping("/accept")
	ResponseEntity<UserAccountResponse> accept(@Valid @RequestBody AcceptInvitationRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(invitationService.accept(request));
	}
}
