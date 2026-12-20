package ng.ereach.facilityserver.iam.entities.enums;

/** The roles a person can hold at a facility (PRD section 4). Being a platform operator is not one of them (D-009). */
public enum StaffRole {

    RECORDS_OFFICER("records_officer"),
    NURSE("nurse"),
    DOCTOR("doctor"),
    LAB_SCIENTIST("lab_scientist"),
    PHARMACIST("pharmacist"),
    CASHIER("cashier"),
    ACCOUNTS_OFFICER("accounts_officer"),
    INSURANCE_OFFICER("insurance_officer"),
    FACILITY_ADMIN("facility_admin"),
    MEDICAL_DIRECTOR("medical_director"),
    DATA_PROTECTION_LEAD("data_protection_lead");

    private final String code;

    StaffRole(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /** Roles only a licensed clinician may hold, so they need a matching licence (PRD F2). */
    public boolean isClinical() {
        return this == NURSE || this == DOCTOR || this == LAB_SCIENTIST || this == PHARMACIST;
    }

    /** Roles that control access or the audit trail need MFA at once; every other role has 30 days (D-028). */
    public boolean needsMfaAtOnce() {
        return this == FACILITY_ADMIN || this == DATA_PROTECTION_LEAD;
    }

    public static StaffRole fromCode(String code) {
        for (StaffRole role : values()) {
            if (role.code.equals(code)) {
                return role;
            }
        }
        throw new IllegalArgumentException("Unknown staff role: '%s'".formatted(code));
    }
}
