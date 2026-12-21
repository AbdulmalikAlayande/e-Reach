package ng.ereach.facilityserver.audit;

import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Something a person did or was refused. Who, where and when are filled in as it is written.
 *
 * @param action such as {@code clinic.create}, the word its permission uses where it has one
 */
public record AuditEvent(String action, String resourceType, @Nullable UUID resourceId, boolean allowed,
						 Map<AuditDetail, Object> details) {

	public AuditEvent {
		details = Map.copyOf(details);
	}

	public static AuditEvent done(String action, String resourceType, @Nullable UUID resourceId) {
		return new AuditEvent(action, resourceType, resourceId, true, Map.of());
	}

	/** @param reason the code of the problem the person was shown, or a fixed word; never what they typed */
	public static AuditEvent refused(String action, String resourceType, @Nullable UUID resourceId, String reason) {
		return new AuditEvent(action, resourceType, resourceId, false, Map.of(AuditDetail.REASON, reason));
	}

	public AuditEvent with(AuditDetail detail, Object value) {
		Map<AuditDetail, Object> more = new EnumMap<>(AuditDetail.class);
		more.putAll(details);
		more.put(detail, value);
		return new AuditEvent(action, resourceType, resourceId, allowed, more);
	}
}
