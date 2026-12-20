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
 */
public record SignedInUser(UUID userId, String username, @Nullable UUID facilityId)
		implements AuthenticatedPrincipal, Serializable {

	/** Signed in, with no facility chosen yet. */
	SignedInUser(UUID userId, String username) {
		this(userId, username, null);
	}

	/** What Spring Session writes in its 100-character principal column; without this it is the whole record as text. */
	@Override
	public String getName() {
		return userId.toString();
	}

	SignedInUser in(UUID chosenFacilityId) {
		return new SignedInUser(userId, username, chosenFacilityId);
	}
}
