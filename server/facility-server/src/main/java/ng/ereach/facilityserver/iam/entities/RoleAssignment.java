package ng.ereach.facilityserver.iam.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import ng.ereach.facilityserver.iam.entities.enums.StaffRole;
import ng.ereach.shared.converters.FacilityIdConverter;
import ng.ereach.shared.entities.BaseEntity;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.Ids;
import org.hibernate.annotations.SoftDelete;
import org.hibernate.annotations.SoftDeleteType;

import java.util.UUID;

/** A role held under a membership. Deleting the row takes the role away from the next request on (PRD F2). */
@Entity
@SoftDelete(strategy = SoftDeleteType.TIMESTAMP, columnName = "deleted_at")
public class RoleAssignment extends BaseEntity {

	@Id
	private UUID id;

	@Column(name = "facility_id", nullable = false, updatable = false)
	@Convert(converter = FacilityIdConverter.class)
	private FacilityId facilityId;

	@Column(name = "membership_id", nullable = false, updatable = false)
	private UUID membershipId;

	@Column(name = "role_code", nullable = false, updatable = false)
	private StaffRole role;

	protected RoleAssignment() {}

	public RoleAssignment(FacilityMembership membership, StaffRole role) {
		this.id = Ids.newId();
		this.facilityId = membership.getFacilityId();
		this.membershipId = membership.getId();
		this.role = role;
	}

	public StaffRole getRole() {
		return role;
	}
}
