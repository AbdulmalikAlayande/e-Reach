package ng.ereach.facilityserver.iam.dtos;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/**
 * What the client shows next after a right password (D-036): nothing more, the MFA code screen, or MFA setup.
 *
 * @param next          the stage the session is now in
 * @param methods       the confirmed MFA methods the code may come from; empty unless {@code next} is MFA_CODE
 * @param mfaRequiredBy when MFA becomes required, shown as a reminder while it has not passed; null once MFA is set up
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SignInResponse(SignInStage next, List<String> methods, @Nullable Instant mfaRequiredBy) {

	/** Sign-in is finished. */
	public static SignInResponse signedIn() {
		return new SignInResponse(SignInStage.SIGNED_IN, List.of(), null);
	}
}
