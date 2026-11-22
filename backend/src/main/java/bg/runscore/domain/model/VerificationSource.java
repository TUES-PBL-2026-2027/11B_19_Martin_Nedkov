package bg.runscore.domain.model;

public enum VerificationSource {
    OFFICIAL_RACE("official_race"),
    STRAVA("strava"),
    SELF_REPORTED("self_reported");

    private final String dbValue;

    VerificationSource(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }
}
