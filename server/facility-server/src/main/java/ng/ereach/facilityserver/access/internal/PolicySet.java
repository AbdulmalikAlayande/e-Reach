package ng.ereach.facilityserver.access.internal;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The policies of this release, checked as a whole when they are read. */
final class PolicySet {

	private static final ObjectMapper YAML =
			YAMLMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

	private final List<Policy> policies;
	private final String version;

	private PolicySet(List<Policy> policies, String version) {
		this.policies = policies;
		this.version = version;
	}

	/** @param policyIds the policies that led to the answer; none when no policy allows it */
	record Decision(boolean allowed, List<String> policyIds) {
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
		StringBuilder checksums = new StringBuilder();
		new TreeMap<>(files).forEach((file, yaml) -> checksums.append(file).append(' ').append(checksum(yaml)).append('\n'));
		return new PolicySet(List.copyOf(policies), checksum(checksums.toString()));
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
	Decision decide(String action, Set<String> roles) {
		List<Policy> matching = policies.stream().filter(policy -> policy.matches(action, roles)).toList();
		List<Policy> denying = matching.stream().filter(policy -> policy.effect() == Policy.Effect.DENY).toList();
		return new Decision(!matching.isEmpty() && denying.isEmpty(),
				(denying.isEmpty() ? matching : denying).stream().map(Policy::id).toList());
	}

	boolean allows(String action, Set<String> roles) {
		return decide(action, roles).allowed();
	}

	/** The SHA-256 of all the files, which every decision is recorded with (ADR-008). */
	String version() {
		return version;
	}

	List<Policy> policies() {
		return policies;
	}

	/** The SHA-256 of one file, the same whether it was checked out with Windows or Linux line endings. */
	static String checksum(String yaml) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(yaml.replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("Every Java runtime has SHA-256", e);
		}
	}

	/** Whether any policy allows this action to someone. */
	boolean covers(String action) {
		return policies.stream().anyMatch(policy -> policy.effect() == Policy.Effect.ALLOW && policy.actions().contains(action));
	}
}
