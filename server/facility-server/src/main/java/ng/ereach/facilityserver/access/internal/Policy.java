package ng.ereach.facilityserver.access.internal;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Set;

/**
 * One access policy, as its YAML file holds it (ADR-008). The vocabulary so far is the person's roles; a key that is
 * not listed here stops the server from starting, so no rule can be written that is silently ignored.
 */
record Policy(String id, int version, Effect effect, Set<String> actions, String resource, Conditions when) {

	enum Effect {
		@JsonProperty("allow") ALLOW,
		@JsonProperty("deny") DENY
	}

	/** @param anyRole the person must hold at least one of these */
	record Conditions(@JsonProperty("subject.roles.any") List<String> anyRole) {
	}

	boolean matches(String action, Set<String> roles) {
		return actions.contains(action) && when.anyRole().stream().anyMatch(roles::contains);
	}
}
