package ng.ereach.facilityserver.access.internal;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The policies of this release, checked as a whole when they are read. */
final class PolicySet {

	private static final ObjectMapper YAML =
			YAMLMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

	private final List<Policy> policies;

	private PolicySet(List<Policy> policies) {
		this.policies = policies;
	}

	/** Reads the files, by name. Any mistake is an error, because a policy that is not understood must never be skipped. */
	static PolicySet read(Map<String, String> files, Set<String> knownRoles) {
		List<Policy> policies = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		files.forEach((file, yaml) -> {
			Policy policy;
			try {
				policy = YAML.readValue(yaml, Policy.class);
			} catch (JacksonException e) {
				throw new IllegalStateException("Policy " + file + " cannot be read: " + e.getOriginalMessage(), e);
			}
			String problem = problemWith(policy, knownRoles);
			if (problem == null && !ids.add(policy.id())) {
				problem = "its id is used twice";
			}
			if (problem != null) {
				throw new IllegalStateException("Policy " + file + " cannot be used: " + problem);
			}
			policies.add(policy);
		});
		return new PolicySet(List.copyOf(policies));
	}

	private static String problemWith(Policy policy, Set<String> knownRoles) {
		if (policy.id() == null || policy.version() < 1 || policy.effect() == null || policy.resource() == null) {
			return "it needs an id, a version from 1, an effect and a resource";
		}
		if (policy.actions() == null || policy.actions().isEmpty()) {
			return "it names no action";
		}
		if (policy.when() == null || policy.when().anyRole() == null || policy.when().anyRole().isEmpty()) {
			return "it has no condition, so it would apply to everyone";
		}
		return knownRoles.containsAll(policy.when().anyRole()) ? null : "it names a role that does not exist";
	}

	/** No matching policy means no, and any deny beats any allow (PRD F3). */
	boolean allows(String action, Set<String> roles) {
		List<Policy> matching = policies.stream().filter(policy -> policy.matches(action, roles)).toList();
		return !matching.isEmpty() && matching.stream().allMatch(policy -> policy.effect() == Policy.Effect.ALLOW);
	}

	/** Whether any policy allows this action to someone. */
	boolean covers(String action) {
		return policies.stream().anyMatch(policy -> policy.effect() == Policy.Effect.ALLOW && policy.actions().contains(action));
	}
}
