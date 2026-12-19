package ng.ereach.facilityserver.iam.errors;

import ng.ereach.shared.errors.EReachException;

public class InvalidCredentialsException extends EReachException {

	public InvalidCredentialsException() {
		super(IamProblem.INVALID_CREDENTIALS, "The username or password is not correct.");
	}
}
