package bg.runscore.domain.model;

public enum RaceStatus {
    UPCOMING("upcoming"),
    LIVE("live"),
    COMPLETED("completed"),
    CANCELLED("cancelled");

    private final String dbValue;

    RaceStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }

    public static RaceStatus fromDbValue(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Race status must not be null");
        }
        for (RaceStatus status : values()) {
            if (status.dbValue.equalsIgnoreCase(value.trim())) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown race status: " + value);
    }
}
