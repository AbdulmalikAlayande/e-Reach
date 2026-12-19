package ng.ereach.facilityserver.iam.dtos;

/**
 * How far a session has got through sign-in (D-036). Each stage is also the granted authority the session holds,
 * so the security rules can say which endpoints each stage may reach.
 */
public enum SignInStage {

	/** The password was right and the account has a confirmed MFA method: only the code may be sent. */
	MFA_CODE,

	/** The password was right, there is no confirmed MFA method and the deadline has passed: only MFA setup. */
	MFA_SETUP,

	/** Sign-in is finished. */
	SIGNED_IN
}
