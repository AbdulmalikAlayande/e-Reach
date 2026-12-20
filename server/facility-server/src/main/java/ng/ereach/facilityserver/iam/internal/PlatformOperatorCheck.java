package ng.ereach.facilityserver.iam.internal;

import ng.ereach.facilityserver.iam.dtos.SignInStage;
import ng.ereach.facilityserver.iam.entities.UserAccount;
import ng.ereach.facilityserver.iam.entities.enums.UserAccountStatus;
import ng.ereach.facilityserver.iam.repositories.UserAccountRepository;
import ng.ereach.facilityserver.iam.services.SignedInUser;
import ng.ereach.shared.id.UserId;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Whether the signed-in person is an active platform operator, read from the database on every request, so a removed
 * flag stops working at once. A stand-in until the policy engine (ER-008) takes this decision (D-048).
 */
@Component
class PlatformOperatorCheck {

	private final UserAccountRepository userAccountRepository;

	PlatformOperatorCheck(UserAccountRepository userAccountRepository) {
		this.userAccountRepository = userAccountRepository;
	}

	AuthorizationDecision decide(Authentication authentication) {
		boolean signedIn = authentication != null && authentication.getAuthorities().stream()
				.anyMatch(authority -> SignInStage.SIGNED_IN.name().equals(authority.getAuthority()));
		return new AuthorizationDecision(signedIn
				&& authentication.getPrincipal() instanceof SignedInUser user
				&& userAccountRepository.findById(new UserId(user.userId())).filter(PlatformOperatorCheck::mayOperate).isPresent());
	}

	private static boolean mayOperate(UserAccount account) {
		return account.isPlatformOperator() && account.getStatus() == UserAccountStatus.ACTIVE;
	}
}
