package ng.ereach.facilityserver.iam.services;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ObjectInputStream;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** ER-009, part 1: the sign-in ID was added to what a session stores. */
class SignedInUserTests {

	/** The same person, as the release before D-055 stored them. */
	private static final String STORED_BEFORE = "rO0ABXNyADJuZy5lcmVhY2guZmFjaWxpdHlzZXJ2ZXIuaWFtLnNlcnZpY2VzLlNpZ25lZEluVXNl"
			+ "cgAAAAAAAAAAAgADTAAKZmFjaWxpdHlJZHQAEExqYXZhL3V0aWwvVVVJRDtMAAZ1c2VySWRxAH4AAUwACHVzZXJuYW1ldAASTGphdmEvbGFuZy9T"
			+ "dHJpbmc7eHBwc3IADmphdmEudXRpbC5VVUlEvJkD95hthS8CAAJKAAxsZWFzdFNpZ0JpdHNKAAttb3N0U2lnQml0c3hwgAAAAAAAAAEBmAAAAABw"
			+ "AHQABGJvbGE=";

	@Test
	@DisplayName("TC-009-14 | A session stored before the upgrade still opens")
	void aSessionStoredBeforeTheUpgradeStillOpens() throws Exception {
		// Given a signed-in person stored by the release before.
		byte[] stored = Base64.getDecoder().decode(STORED_BEFORE);

		// When this release reads them.
		Object user = new ObjectInputStream(new ByteArrayInputStream(stored)).readObject();

		// Then it is the same person, without a sign-in ID.
		assertEquals(new SignedInUser(UUID.fromString("01980000-0000-7000-8000-000000000001"), "bola", null, null), user);
	}
}
