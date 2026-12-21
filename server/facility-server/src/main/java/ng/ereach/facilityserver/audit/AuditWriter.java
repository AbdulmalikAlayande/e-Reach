package ng.ereach.facilityserver.audit;

/**
 * Adds to the audit trail (PRD F4). The facility and the person come from the transaction, so the work must run inside
 * a {@code FacilityContext}, as every write does.
 */
public interface AuditWriter {

	/** Joins the caller's transaction, which must exist: the change and its event are saved together or not at all. */
	void record(AuditEvent event);

	/** Saves the event in a transaction of its own, so it survives the request it is about being refused. */
	void recordAlone(AuditEvent event);
}
