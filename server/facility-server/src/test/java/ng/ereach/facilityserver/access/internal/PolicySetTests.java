package ng.ereach.facilityserver.access.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ER-008, part 1: what written policies allow, without Spring or a database. */
class PolicySetTests {

	private static final Set<String> ROLES = Set.of("platform_operator", "records_officer", "nurse", "doctor", "lab_scientist",
			"pharmacist", "cashier", "accounts_officer", "insurance_officer", "facility_admin", "medical_director",
			"data_protection_lead");

	private static String policy(String id, String effect, String action, String role) {
		return """
				id: %s
				version: 1
				effect: %s
				actions: [%s]
				resource: visit
				when:
				  subject.roles.any: [%s]
				""".formatted(id, effect, action, role);
	}

	@Test
	@DisplayName("TC-008-01 | No matching policy means no")
	void noMatchingPolicyMeansNo() {
		// Given a policy that lets nurses open a visit.
		PolicySet policies = PolicySet.read(Map.of("a.yaml", policy("a", "allow", "visit.open", "nurse")), ROLES);

		// When people ask, then only a nurse may, and only that.
		assertTrue(policies.allows("visit.open", Set.of("nurse", "cashier")));
		assertFalse(policies.allows("visit.open", Set.of("cashier")));
		assertFalse(policies.allows("visit.open", Set.of()));
		assertFalse(policies.allows("visit.close", Set.of("nurse")));
	}

	@Test
	@DisplayName("TC-008-02 | A deny beats an allow")
	void denyBeatsAnAllow() {
		// Given one policy that lets nurses open a visit, and one that refuses cashiers.
		PolicySet policies = PolicySet.read(Map.of("a.yaml", policy("a", "allow", "visit.open", "nurse"),
				"b.yaml", policy("b", "deny", "visit.open", "cashier")), ROLES);

		// When a nurse asks, and then a nurse who is also a cashier, then only the first may.
		assertTrue(policies.allows("visit.open", Set.of("nurse")));
		assertFalse(policies.allows("visit.open", Set.of("nurse", "cashier")));
	}

	@Test
	@DisplayName("TC-008-03 | A policy that cannot be used stops the start")
	void policyThatCannotBeUsedStopsTheStart() {
		// Given policies with one mistake each.
		String good = policy("a", "allow", "visit.open", "nurse");
		List<String> mistakes = List.of(
				good + "note: not a key\n",
				good + "  environment.mfaDone: true\n",
				good.replace("effect: allow", "effect: maybe"),
				good.replace("[nurse]", "[nurze]"),
				good.substring(0, good.indexOf("when:")),
				good.replace("[visit.open]", "[]"));

		// When each is read, then the error names the file.
		for (String mistake : mistakes) {
			IllegalStateException error = assertThrows(IllegalStateException.class,
					() -> PolicySet.read(Map.of("wrong.yaml", mistake), ROLES), mistake);
			assertTrue(error.getMessage().contains("wrong.yaml"));
		}

		// And two policies cannot share an id.
		assertThrows(IllegalStateException.class, () -> PolicySet.read(Map.of("a.yaml", good, "b.yaml", good), ROLES));
	}

	@Test
	@DisplayName("TC-008-04 | The release's policies give each role exactly its actions")
	void releasePoliciesGiveEachRoleExactlyItsActions() throws Exception {
		// Given the policy files of this release, and who should be able to do what.
		PolicySet policies = PolicySet.read(AccessConfiguration.policyFiles(), ROLES);
		Map<String, Set<String>> expected = Map.of(
				"facility.create", Set.of("platform_operator"),
				"facility.invite_first_admin", Set.of("platform_operator"),
				"invitation.create", Set.of("facility_admin"),
				"clinic.create", Set.of("facility_admin"),
				"clinic.read", ROLES.stream().filter(role -> !role.equals("platform_operator")).collect(Collectors.toSet()));

		// When every role asks for every action, then exactly those may.
		expected.forEach((action, allowed) -> {
			for (String role : ROLES) {
				assertEquals(allowed.contains(role), policies.allows(action, Set.of(role)), role + " " + action);
			}
		});
	}
}
