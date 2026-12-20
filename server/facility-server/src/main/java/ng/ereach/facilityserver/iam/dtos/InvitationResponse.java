package ng.ereach.facilityserver.iam.dtos;

import java.time.Instant;

/** A new invitation. This is the only time the joining code is shown (D-050), so it must never be logged or stored. */
public record InvitationResponse(
		String id,
		String facilityId,
		String facilityName,
		String fullName,
		String email,
		String joiningCode,
		Instant expiresAt
) {

	/** Leaves the code out, so printing this record by mistake does not reveal it. */
	@Override
	public String toString() {
		return "InvitationResponse[id=" + id + ", facilityId=" + facilityId + "]";
	}
}
