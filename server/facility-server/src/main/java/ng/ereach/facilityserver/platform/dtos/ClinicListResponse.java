package ng.ereach.facilityserver.platform.dtos;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The clinics of one facility, in the shape of every list (PRD section 10).
 *
 * @param nextCursor always null: a facility has few enough clinics to send them all (D-054)
 */
public record ClinicListResponse(List<ClinicResponse> items, @Nullable String nextCursor) {
}
