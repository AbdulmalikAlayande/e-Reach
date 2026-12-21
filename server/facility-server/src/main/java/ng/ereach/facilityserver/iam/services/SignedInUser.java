package ng.ereach.facilityserver.iam.services;

import org.jspecify.annotations.Nullable;
import org.springframework.security.core.AuthenticatedPrincipal;

import java.io.Serializable;
import java.util.UUID;

/**
 * The principal kept in the server session: the account's ID and username and the facility they chose, never a hash
 * or a secret. It is Serializable because Spring Session JDBC stores the security context in the database.
 *
 * @param facilityId the facility the person is working in; null until they choose one (D-051)
 * @param signInId   joins the audit events of one sign-in, and stays the same when the session ID changes; null in a
 *                   session stored before D-055
 */
public record SignedInUser(UUID userId, String username, @Nullable UUID facilityId, @Nullable UUID signInId)
		implements AuthenticatedPrincipal, Serializable {

	/** What Spring Session writes in its 100-character principal column; without this it is the whole record as text. */
	@Override
	public String getName() {
		return userId.toString();
	}

	/** The same sign-in, working in this facility, or in none. */
	SignedInUser in(@Nullable UUID chosenFacilityId) {
		return new SignedInUser(userId, username, chosenFacilityId, signInId);
	}
}
