package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.iam.dtos.AcceptInvitationRequest;
import ng.ereach.facilityserver.iam.dtos.InvitationResponse;
import ng.ereach.facilityserver.iam.dtos.InviteFirstAdminRequest;
import ng.ereach.facilityserver.iam.dtos.InviteStaffRequest;
import ng.ereach.facilityserver.iam.dtos.UserAccountResponse;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.UserId;

/** How people are invited to join a facility (D-010, D-050). */
public interface InvitationService {

	/** The signed-in platform operator invites a facility's first facility admin, replacing any unused invitation. */
	InvitationResponse inviteFirstAdmin(FacilityId facilityId, InviteFirstAdminRequest request);

	/** The facility admin invites someone to the facility they are working in, replacing that person's unused invitation. */
	InvitationResponse inviteStaff(InviteStaffRequest request);

	/**
	 * A person who holds a joining code makes their own account, which joins the facility with the invitation's roles.
	 * They then sign in as usual. Only a finished acceptance uses the code up.
	 */
	UserAccountResponse accept(AcceptInvitationRequest request);

	/**
	 * A person who has an account joins with it. The caller has checked their PIN. A membership here that is over
	 * makes way for the new one, and none of its roles come back (D-053).
	 *
	 * @return whether a new role needs MFA at once and the account has none
	 */
	boolean joinWithAccount(String joiningCode, UserId userId);
}
