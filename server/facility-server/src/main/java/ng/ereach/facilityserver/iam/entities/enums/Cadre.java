package ng.ereach.facilityserver.iam.entities.enums;

/** A clinician's profession, the body that licenses it, and the role it qualifies for (D-012, D-052). */
public enum Cadre {

    DOCTOR("doctor", "MDCN", StaffRole.DOCTOR),
    NURSE("nurse", "NMCN", StaffRole.NURSE),
    MIDWIFE("midwife", "NMCN", StaffRole.NURSE),
    PHARMACIST("pharmacist", "PCN", StaffRole.PHARMACIST),
    PHARMACY_TECHNICIAN("pharmacy_technician", "PCN", StaffRole.PHARMACIST),
    MEDICAL_LABORATORY_SCIENTIST("medical_laboratory_scientist", "MLSCN", StaffRole.LAB_SCIENTIST),
    MEDICAL_LABORATORY_TECHNICIAN("medical_laboratory_technician", "MLSCN", StaffRole.LAB_SCIENTIST);

    private final String code;
    private final String licenceBody;
    private final StaffRole role;

    Cadre(String code, String licenceBody, StaffRole role) {
        this.code = code;
        this.licenceBody = licenceBody;
        this.role = role;
    }

    public String getCode() {
        return code;
    }

    public String getLicenceBody() {
        return licenceBody;
    }

    public StaffRole getRole() {
        return role;
    }

    public static Cadre fromCode(String code) {
        for (Cadre cadre : values()) {
            if (cadre.code.equals(code)) {
                return cadre;
            }
        }
        throw new IllegalArgumentException("Unknown cadre: '%s'".formatted(code));
    }
}
