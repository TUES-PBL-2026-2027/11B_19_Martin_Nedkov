package bg.runscore.domain.model;

public enum ResultStatus {
    REGISTERED("registered"),
    RUNNING("running"),
    FINISHED("finished"),
    DNF("dnf"),
    DNS("dns"),
    DSQ("dsq");

    private final String dbValue;

    ResultStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }

    public static ResultStatus fromDbValue(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Result status must not be null");
        }
        for (ResultStatus status : values()) {
            if (status.dbValue.equalsIgnoreCase(value.trim())) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown result status: " + value);
    }
}
