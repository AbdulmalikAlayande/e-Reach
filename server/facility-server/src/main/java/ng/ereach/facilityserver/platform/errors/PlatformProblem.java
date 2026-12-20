package ng.ereach.facilityserver.platform.errors;

import ng.ereach.shared.errors.ProblemType;

/** Problems only platform reports. */
public enum PlatformProblem implements ProblemType {

	UNKNOWN_LGA(400, "This LGA is not in the chosen state"),
	/** Also when the facility that held it was deleted (D-047). */
	HOSPITAL_PREFIX_TAKEN(409, "This hospital number prefix is not available"),
	FACILITY_CODE_TAKEN(409, "Another facility has this national facility code"),
	CLINIC_CODE_TAKEN(409, "Another clinic of this facility has this code");

	private final int status;
	private final String title;

	PlatformProblem(int status, String title) {
		this.status = status;
		this.title = title;
	}

	@Override public String code() { return name(); }
	@Override public int status() { return status; }
	@Override public String title() { return title; }
}
