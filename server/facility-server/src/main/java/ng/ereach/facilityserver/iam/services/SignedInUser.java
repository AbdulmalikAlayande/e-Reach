package ng.ereach.facilityserver.iam.services;

import java.io.Serializable;
import java.util.UUID;

/**
 * The principal kept in the server session. It holds only the account's ID and username, never a hash or a
 * secret, and is Serializable because Spring Session JDBC stores the security context in the database.
 */
public record SignedInUser(UUID userId, String username) implements Serializable {
}
