package ng.ereach.facilityserver.access;

import java.util.Set;

/** What the policy engine needs to know about the person asking. The iam module answers it, so access calls nobody. */
public interface SubjectLookup {

	/**
	 * The roles the current person holds now, read from the database: those in the facility they are working in, or
	 * {@code platform_operator} outside any facility.
	 */
	Set<String> currentRoles();

	/** Every role there is, so a policy that names another one stops the server from starting. */
	Set<String> knownRoles();
}
