package ng.ereach.facilityserver.iam.internal;

import ng.ereach.facilityserver.access.SubjectLookup;
import ng.ereach.facilityserver.iam.entities.enums.StaffRole;
import ng.ereach.facilityserver.iam.entities.enums.UserAccountStatus;
import ng.ereach.facilityserver.iam.repositories.RoleAssignmentRepository;
import ng.ereach.facilityserver.iam.repositories.UserAccountRepository;
import ng.ereach.facilityserver.platform.FacilityContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tells the policy engine which roles the current person holds. They are read on every request, so a role or an
 * operator flag that is removed stops working at once (PRD F2, D-048). Being an operator counts only outside a
 * facility, and facility roles only inside their own, so neither ever adds to the other.
 */
@Component
class CurrentSubject implements SubjectLookup {

	private static final String PLATFORM_OPERATOR = "platform_operator";

	private final RoleAssignmentRepository roleAssignmentRepository;
	private final UserAccountRepository userAccountRepository;
	private final TransactionTemplate transaction;

	CurrentSubject(RoleAssignmentRepository roleAssignmentRepository, UserAccountRepository userAccountRepository,
				   TransactionTemplate transaction) {
		this.roleAssignmentRepository = roleAssignmentRepository;
		this.userAccountRepository = userAccountRepository;
		this.transaction = transaction;
	}

	@Override
	public Set<String> currentRoles() {
		if (!FacilityContext.isBound()) {
			return Set.of();
		}
		FacilityContext context = FacilityContext.getCurrent();
		return transaction.execute(_ -> context.facilityId() == null ? operatorRole(context) : facilityRoles(context));
	}

	private Set<String> operatorRole(FacilityContext context) {
		return userAccountRepository.findById(context.userId())
				.filter(account -> account.isPlatformOperator() && account.getStatus() == UserAccountStatus.ACTIVE)
				.map(_ -> Set.of(PLATFORM_OPERATOR)).orElse(Set.of());
	}

	private Set<String> facilityRoles(FacilityContext context) {
		return roleAssignmentRepository.findRoles(context.facilityId(), context.userId()).stream()
				.map(StaffRole::getCode).collect(Collectors.toSet());
	}

	@Override
	public Set<String> knownRoles() {
		return Stream.concat(Stream.of(PLATFORM_OPERATOR), Arrays.stream(StaffRole.values()).map(StaffRole::getCode))
				.collect(Collectors.toSet());
	}
}
