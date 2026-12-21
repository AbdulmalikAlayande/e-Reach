package ng.ereach.facilityserver.audit.internal;

import ng.ereach.facilityserver.audit.AuditEvent;
import ng.ereach.facilityserver.audit.AuditWriter;
import ng.ereach.facilityserver.audit.RequestAudit;
import ng.ereach.shared.id.Ids;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The database fills in the facility and the person from the transaction, as it does for the author columns. */
@Service
class AuditWriterImpl implements AuditWriter {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final JdbcTemplate jdbcTemplate;

	AuditWriterImpl(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(AuditEvent event) {
		insert(event);
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordAlone(AuditEvent event) {
		insert(event);
	}

	private void insert(AuditEvent event) {
		RequestAudit.Decision decision = RequestAudit.decision();
		Map<String, Object> details = new TreeMap<>();
		event.details().forEach((detail, value) -> details.put(detail.key(), value));
		jdbcTemplate.update("""
				INSERT INTO audit_event (id, actor_roles, sign_in_id, action, resource_type, resource_id, decision,
				                         policy_ids, policy_version, client_ip, details)
				VALUES (?, string_to_array(?, ','), ?::uuid, ?, ?, ?::uuid, ?, string_to_array(?, ','), ?, ?::inet, ?::jsonb)
				""", Ids.newId(), joined(decision == null ? List.of() : decision.roles()), text(RequestAudit.signIn()),
				event.action(), event.resourceType(), text(event.resourceId()), event.allowed() ? "allow" : "deny",
				joined(decision == null ? List.of() : decision.policyIds()),
				decision == null ? null : decision.policyVersion(), RequestAudit.clientIp(), JSON.writeValueAsString(details));
	}

	/** Role codes and policy IDs hold no comma. PostgreSQL turns an empty text into an empty array. */
	private static String joined(Collection<String> words) {
		return words.stream().sorted().reduce((left, right) -> left + "," + right).orElse("");
	}

	private static String text(Object value) {
		return value == null ? null : value.toString();
	}
}
