package ng.ereach.facilityserver.iam.services;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.ereach.facilityserver.iam.dtos.JoinFacilityRequest;
import ng.ereach.facilityserver.iam.dtos.MfaResponse;
import ng.ereach.facilityserver.iam.dtos.MfaVerifyRequest;
import ng.ereach.facilityserver.iam.dtos.SessionResponse;
import ng.ereach.facilityserver.iam.dtos.SignInRequest;
import ng.ereach.facilityserver.iam.dtos.SignInResponse;
import ng.ereach.facilityserver.iam.dtos.SignInWithMfaRequest;
import ng.ereach.shared.id.FacilityId;

/**
 * Sign-in (items 2 to 4 and 6, D-035, D-036). A session moves through the stages of {@code SignInStage}, and gets a
 * new session ID each time it gains power. Every failure is the same 401 INVALID_CREDENTIALS, which never says what
 * was wrong, and no failure ever locks the account.
 */
public interface AuthService {

	/** Checks the username and password, and says what comes next: nothing, the MFA code, or MFA setup. */
	SignInResponse signIn(SignInRequest request, HttpServletRequest servletRequest, HttpServletResponse servletResponse);

	/** Checks the MFA code of a session at the MFA_CODE stage; a wrong code counts in the password backoff. */
	SignInResponse verifyMfa(MfaVerifyRequest request, HttpServletRequest servletRequest,
							 HttpServletResponse servletResponse);

	/** The password and the MFA code in one request, the way past a backoff on one's own PC, with its own limit (item 6). */
	SignInResponse signInWithMfa(SignInWithMfaRequest request, HttpServletRequest servletRequest,
								 HttpServletResponse servletResponse);

	/** Starts, or restarts, setup of an MFA method for the signed-in account (D-026). */
	MfaResponse startMfaSetup(String method);

	/**
	 * Confirms the signed-in account's MFA method with its first proof. At the MFA_SETUP stage this finishes sign-in;
	 * for the first platform operator it also closes the set-up path (D-024).
	 */
	MfaResponse confirmMfaSetup(String method, String code, HttpServletRequest servletRequest,
								HttpServletResponse servletResponse);

	/** Ends the session at any stage, deleting it from the server and not only the cookie (item 7). */
	void signOut(HttpServletRequest servletRequest);

	/** Chooses the facility the session works in, or switches to it, with a new session ID (items 18 and 19, D-051). */
	SessionResponse selectFacility(FacilityId facilityId, HttpServletRequest servletRequest,
								   HttpServletResponse servletResponse);

	/**
	 * Joins another facility on this server with a joining code and the person's PIN (item 17, D-053). The third wrong
	 * PIN ends the session. A new role that needs MFA sends an account without it to MFA setup.
	 */
	SessionResponse joinFacility(JoinFacilityRequest request, HttpServletRequest servletRequest,
								 HttpServletResponse servletResponse);

	/** Who the session belongs to and how far it has got, and the facilities they can work in. */
	SessionResponse currentSession();
}
