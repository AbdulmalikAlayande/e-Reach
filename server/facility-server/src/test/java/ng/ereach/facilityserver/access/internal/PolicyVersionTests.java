package ng.ereach.facilityserver.access.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** ER-009, part 1: a decision is recorded with the version of the policies that made it. */
class PolicyVersionTests {

	private static final Set<String> ROLES = Set.of("platform_operator", "records_officer", "nurse", "doctor", "lab_scientist",
			"pharmacist", "cashier", "accounts_officer", "insurance_officer", "facility_admin", "medical_director",
			"data_protection_lead");

	private static final String POLICY = """
			id: clinic-read
			version: 1
			effect: allow
			actions: [clinic.read]
			resource: clinic
			when:
			  subject.roles.any: [nurse]
			""";

	private static String versionOf(String yaml) {
		return PolicySet.read(Map.of("clinic-read.yaml", yaml), ROLES).version();
	}

	@Test
	@DisplayName("TC-009-12 | A policy cannot change under the same version")
	void aPolicyCannotChangeUnderTheSameVersion() throws IOException {
		// Given the ID, version and checksum of every policy, as last agreed.
		List<String> agreed;
		try (InputStream lock = getClass().getResourceAsStream("/policies.lock")) {
			agreed = new String(lock.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.startsWith("#")).toList();
		}

		// When the same list is made from the policies in this release.
		List<String> now = new ArrayList<>();
		AccessConfiguration.policyFiles().forEach((file, yaml) -> {
			Policy policy = PolicySet.read(Map.of(file, yaml), ROLES).policies().getFirst();
			now.add(policy.id() + " " + policy.version() + " " + PolicySet.checksum(yaml));
		});

		// Then nothing differs. When this fails, raise the changed policy's version and put its new line in policies.lock.
		assertEquals(agreed, now);
	}

	@Test
	@DisplayName("TC-009-13 | The version follows the content, not the line endings")
	void theVersionFollowsTheContent() {
		// Given one policy.
		String version = versionOf(POLICY);

		// When it is checked out with Windows line endings, and when its content changes.
		String onWindows = versionOf(POLICY.replace("\n", "\r\n"));
		String changed = versionOf(POLICY.replace("[nurse]", "[doctor]"));

		// Then only the change gives a new version.
		assertEquals(version, onWindows);
		assertNotEquals(version, changed);
	}
}
