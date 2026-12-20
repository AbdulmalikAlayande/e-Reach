package ng.ereach.facilityserver.iam.services;

import ng.ereach.facilityserver.iam.dtos.FacilityChoice;
import ng.ereach.facilityserver.iam.entities.FacilityMembership;
import ng.ereach.facilityserver.iam.repositories.FacilityMembershipRepository;
import ng.ereach.facilityserver.platform.FacilityContext;
import ng.ereach.facilityserver.platform.FacilityDirectory;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.UserId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

@Service
class MembershipServiceImpl implements MembershipService {

	private static final ZoneId NIGERIA = ZoneId.of("Africa/Lagos");

	private final FacilityMembershipRepository membershipRepository;
	private final FacilityDirectory facilityDirectory;
	private final TransactionTemplate transaction;
	private final Clock clock;

	MembershipServiceImpl(FacilityMembershipRepository membershipRepository, FacilityDirectory facilityDirectory,
						  TransactionTemplate transaction, Clock clock) {
		this.membershipRepository = membershipRepository;
		this.facilityDirectory = facilityDirectory;
		this.transaction = transaction;
		this.clock = clock;
	}

	@Override
	public List<FacilityChoice> currentFacilities(UserId userId) {
		return choices(userId, () -> membershipRepository.findByUserAccountId(userId));
	}

	@Override
	public Optional<FacilityChoice> currentFacility(UserId userId, FacilityId facilityId) {
		return choices(userId, () -> membershipRepository.findByUserAccountIdAndFacilityId(userId, facilityId))
				.stream().findFirst();
	}

	/** Runs as the person with no facility, because row-level security always shows people their own memberships. */
	private List<FacilityChoice> choices(UserId userId, Supplier<Collection<FacilityMembership>> memberships) {
		LocalDate today = LocalDate.now(clock.withZone(NIGERIA));
		return FacilityContext.callWithContext(FacilityContext.forUserOnly(userId), () -> transaction.execute(_ ->
				memberships.get().stream()
						.filter(membership -> membership.isCurrentOn(today))
						.flatMap(membership -> facilityDirectory.findActiveName(membership.getFacilityId())
								.map(name -> new FacilityChoice(membership.getFacilityId().toString(), name)).stream())
						.sorted(Comparator.comparing(FacilityChoice::name))
						.toList()));
	}
}
