package ng.ereach.facilityserver.iam.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import ng.ereach.facilityserver.iam.entities.enums.Cadre;
import ng.ereach.shared.converters.UserIdConverter;
import ng.ereach.shared.entities.BaseEntity;
import ng.ereach.shared.id.Ids;
import ng.ereach.shared.id.UserId;
import org.hibernate.annotations.SoftDelete;
import org.hibernate.annotations.SoftDeleteType;

import java.util.UUID;

/** A clinician's licence. It belongs to the person, not to a facility, and no two people share one (D-012). */
@Entity
@SoftDelete(strategy = SoftDeleteType.TIMESTAMP, columnName = "deleted_at")
public class PractitionerProfile extends BaseEntity {

	@Id
	private UUID id;

	@Column(name = "user_account_id", nullable = false, updatable = false)
	@Convert(converter = UserIdConverter.class)
	private UserId userAccountId;

	private Cadre cadre;
	private String licenceBody;
	private String licenceNumber;
	private String specialty;

	protected PractitionerProfile() {}

	public PractitionerProfile(UserId userAccountId, Cadre cadre, String licenceNumber, String specialty) {
		this.id = Ids.newId();
		this.userAccountId = userAccountId;
		this.cadre = cadre;
		this.licenceBody = cadre.getLicenceBody();
		this.licenceNumber = licenceNumber;
		this.specialty = specialty;
	}

	public boolean isLicence(String licenceBody, String licenceNumber) {
		return this.licenceBody.equals(licenceBody) && this.licenceNumber.equals(licenceNumber);
	}

	public UserId getUserAccountId() {
		return userAccountId;
	}
}
