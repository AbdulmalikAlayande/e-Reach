package ng.ereach.facilityserver.iam.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import ng.ereach.facilityserver.iam.entities.enums.MembershipStatus;
import ng.ereach.shared.converters.FacilityIdConverter;
import ng.ereach.shared.converters.UserIdConverter;
import ng.ereach.shared.entities.BaseEntity;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.Ids;
import ng.ereach.shared.id.UserId;
import org.hibernate.annotations.SoftDelete;
import org.hibernate.annotations.SoftDeleteType;

import java.time.LocalDate;
import java.util.UUID;

/** A person working at a facility, from one date and perhaps to another (PRD F2). */
@Entity
@SoftDelete(strategy = SoftDeleteType.TIMESTAMP, columnName = "deleted_at")
public class FacilityMembership extends BaseEntity {

	@Id
	private UUID id;

	@Column(name = "facility_id", nullable = false, updatable = false)
	@Convert(converter = FacilityIdConverter.class)
	private FacilityId facilityId;

	@Column(name = "user_account_id", nullable = false, updatable = false)
	@Convert(converter = UserIdConverter.class)
	private UserId userAccountId;

	private String department;
	private MembershipStatus status = MembershipStatus.ACTIVE;
	private LocalDate validFrom;
	private LocalDate validTo;

	protected FacilityMembership() {}

	public FacilityMembership(FacilityId facilityId, UserId userAccountId, String department, LocalDate validFrom,
							  LocalDate validTo) {
		this.id = Ids.newId();
		this.facilityId = facilityId;
		this.userAccountId = userAccountId;
		this.department = department;
		this.validFrom = validFrom;
		this.validTo = validTo;
	}

	/** Whether it grants access on this day; both dates count. */
	public boolean isCurrentOn(LocalDate day) {
		return status == MembershipStatus.ACTIVE && !day.isBefore(validFrom) && (validTo == null || !day.isAfter(validTo));
	}

	/** Whether it has ended by this day. A suspended membership, or one that has not started, is not over. */
	public boolean isOverOn(LocalDate day) {
		return status == MembershipStatus.ENDED || (validTo != null && day.isAfter(validTo));
	}

	public UUID getId() {
		return id;
	}

	public FacilityId getFacilityId() {
		return facilityId;
	}
}
