package ng.ereach.facilityserver.audit;

/**
 * The only details an audit event may hold (ADR-009, D-055). Being an enum, it is the allowlist. Never add one whose
 * value a person types freely, or that says anything about a patient.
 */
public enum AuditDetail {

	/** The roles an invitation or a membership gives. */
	ROLE_CODES("roleCodes"),
	/** Why it was refused: the code of the problem. */
	REASON("reason"),
	/** The MFA method that was set up or used. */
	MFA_METHOD("mfaMethod");

	private final String key;

	AuditDetail(String key) {
		this.key = key;
	}

	public String key() {
		return key;
	}
}
