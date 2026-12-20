package ng.ereach.facilityserver.iam.dtos;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Who the current session belongs to and how far it has got through sign-in (D-036).
 *
 * @param facility   the facility the person is working in; null until one is chosen, or once access to it has ended
 * @param facilities the facilities they can work in now; empty until sign-in is finished (D-051)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SessionResponse(String username, SignInStage stage, @Nullable FacilityChoice facility,
							  List<FacilityChoice> facilities) {
}
