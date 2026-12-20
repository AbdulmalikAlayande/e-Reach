package ng.ereach.facilityserver.iam.errors;

import ng.ereach.shared.errors.ProblemType;

/** Problems only iam reports. */
public enum IamProblem implements ProblemType {

	MFA_METHOD_NOT_SUPPORTED(400, "This MFA method is not supported"),
	MFA_ALREADY_CONFIGURED(409, "This MFA method is already set up"),
	MFA_NOT_CONFIRMED(409, "This MFA method has not finished setup"),
	INVALID_MFA_CODE(422, "The MFA code is not valid"),
	/** An MFA method that exists but is not built yet (D-026). */
	MFA_METHOD_NOT_AVAILABLE(501, "This MFA method is not available yet"),
	/** Only where someone chooses a username; sign-in never says this (D-025). */
	USERNAME_TAKEN(409, "This username is not available"),
	/** The platform operator invites only a facility's first admin (D-050). */
	FACILITY_HAS_ADMIN(409, "This facility already has a facility admin"),
	ALREADY_MEMBER(409, "This person already works at this facility"),
	LICENCE_TAKEN(409, "Another account has this licence"),
	/** Unknown, expired, replaced or used: one answer for all (D-050). */
	JOINING_CODE_INVALID(422, "The joining code is not valid"),
	/** Shown only to someone who holds a valid joining code (D-025). */
	ACCOUNT_EXISTS(409, "You already have an account on this server"),
	/** Shown only to someone who holds a valid joining code (D-053). */
	INVITATION_FOR_SOMEONE_ELSE(409, "This invitation is for another email address"),
	LICENCE_DIFFERS(409, "The invitation names another licence than your account has"),
	INVALID_PIN(422, "The PIN is not valid"),
	// Working in one facility at a time (D-051).
	FACILITY_CONTEXT_MISSING(400, "An X-Facility-Context header is required"),
	FACILITY_ACCESS_ENDED(403, "You no longer have access to this facility"),
	FACILITY_NOT_CHOSEN(409, "No facility is chosen"),
	FACILITY_CHANGED(409, "You have switched to another facility"),
	INVALID_CREDENTIALS(401, "Sign-in failed");

	private final int status;
	private final String title;

	IamProblem(int status, String title) {
		this.status = status;
		this.title = title;
	}

	@Override public String code() { return name(); }
	@Override public int status() { return status; }
	@Override public String title() { return title; }
}