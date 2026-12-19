package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.iam.dtos.CreatePlatformOperatorRequest;
import ng.ereach.facilityserver.iam.dtos.UserAccountResponse;

/**
 * The "set up a new facility server" path of the start screen (item 1, D-008, D-024, D-029, D-031): creates the
 * first platform operator. The operator then signs in and sets up MFA like anyone past their deadline (D-036);
 * confirming it closes this path, which answers 404 from then on.
 */
public interface PlatformSetupService {

	/**
	 * Creates the first operator. An earlier run that never confirmed MFA is replaced: its account and pending
	 * method are soft-deleted first, so the same username and email can be used again (D-024). A username already
	 * held, ignoring case, is 409 USERNAME_TAKEN (D-025).
	 */
	UserAccountResponse createPlatformOperator(CreatePlatformOperatorRequest request);

}
