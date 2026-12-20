package ng.ereach.facilityserver.iam.dtos;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** The facility to work in from now on. */
public record SelectFacilityRequest(@NotNull UUID facilityId) {
}
