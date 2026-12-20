package ng.ereach.facilityserver.iam.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import ng.ereach.facilityserver.iam.entities.enums.Cadre;
import ng.ereach.facilityserver.iam.entities.enums.StaffRole;
import ng.ereach.shared.converters.FacilityIdConverter;
import ng.ereach.shared.converters.UserIdConverter;
import ng.ereach.shared.entities.BaseEntity;
import ng.ereach.shared.id.FacilityId;
import ng.ereach.shared.id.Ids;
import ng.ereach.shared.id.UserId;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SoftDelete;
import org.hibernate.annotations.SoftDeleteType;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** An invitation to join one facility (D-010, D-050). It holds a hash of the joining code, never the code. */
@Entity
@SoftDelete(strategy = SoftDeleteType.TIMESTAMP, columnName = "deleted_at")
public class Invitation extends BaseEntity {

	@Id
	private UUID id;

	@Column(name = "facility_id", nullable = false, updatable = false)
	@Convert(converter = FacilityIdConverter.class)
	private FacilityId facilityId;

	private byte[] codeHash;
	private String fullName;
	private String email;
	private String phone;
	private String department;

	@JdbcTypeCode(SqlTypes.ARRAY)
	private String[] roleCodes;

	private LocalDate validFrom;
	private LocalDate validTo;
	private Instant expiresAt;
	private Instant acceptedAt;

	@Convert(converter = UserIdConverter.class)
	private UserId acceptedBy;

	private Cadre cadre;
	private String licenceBody;
	private String licenceNumber;
	private String specialty;

	protected Invitation() {}

	public Invitation(FacilityId facilityId, byte[] codeHash, Instant expiresAt, List<StaffRole> roles, String fullName,
					  String email, LocalDate validFrom, LocalDate validTo) {
		this.id = Ids.newId();
		this.facilityId = facilityId;
		this.codeHash = codeHash;
		this.expiresAt = expiresAt;
		this.roleCodes = roles.stream().map(StaffRole::getCode).toArray(String[]::new);
		this.fullName = fullName;
		this.email = email.toLowerCase(Locale.ROOT);
		this.validFrom = validFrom;
		this.validTo = validTo;
	}

	/** The licence the person's profile will hold; only for a clinician. */
	public void setLicence(Cadre cadre, String licenceNumber, String specialty) {
		this.cadre = cadre;
		this.licenceBody = cadre.getLicenceBody();
		this.licenceNumber = licenceNumber;
		this.specialty = specialty;
	}

	/** Null for anyone who is not a clinician. */
	public Cadre getCadre() {
		return cadre;
	}

	public String getLicenceNumber() {
		return licenceNumber;
	}

	public String getSpecialty() {
		return specialty;
	}

	public void setPhone(String phone) {
		this.phone = phone;
	}

	public void setDepartment(String department) {
		this.department = department;
	}

	/** Whether the code still works: not used, and not past its 7 days. */
	public boolean isOpen(Instant now) {
		return acceptedAt == null && now.isBefore(expiresAt);
	}

	public void accept(UserId by, Instant now) {
		this.acceptedBy = by;
		this.acceptedAt = now;
	}

	public FacilityId getFacilityId() {
		return facilityId;
	}

	public List<StaffRole> getRoles() {
		return Arrays.stream(roleCodes).map(StaffRole::fromCode).toList();
	}

	public String getPhone() {
		return phone;
	}

	public String getDepartment() {
		return department;
	}

	public LocalDate getValidFrom() {
		return validFrom;
	}

	public LocalDate getValidTo() {
		return validTo;
	}

	public UUID getId() {
		return id;
	}

	public String getFullName() {
		return fullName;
	}

	public String getEmail() {
		return email;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}
}
