package ng.ereach.facilityserver.iam.entities.enums;

public enum MembershipStatus {

    ACTIVE("active"),
    SUSPENDED("suspended"),
    ENDED("ended");

    private final String status;

    MembershipStatus(String status) {
        this.status = status;
    }

    public String getStatus() {
        return status;
    }

    public static MembershipStatus fromStatus(String status) {
        for (MembershipStatus membershipStatus : values()) {
            if (membershipStatus.status.equals(status)) {
                return membershipStatus;
            }
        }
        throw new IllegalArgumentException("Unknown membership status: '%s'".formatted(status));
    }
}
