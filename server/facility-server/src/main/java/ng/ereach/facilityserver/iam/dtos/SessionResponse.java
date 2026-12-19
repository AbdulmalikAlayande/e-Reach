package ng.ereach.facilityserver.iam.dtos;

/** Who the current session belongs to and how far it has got through sign-in (D-036). */
public record SessionResponse(String username, SignInStage stage) {
}
