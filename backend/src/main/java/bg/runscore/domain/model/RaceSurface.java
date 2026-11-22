package bg.runscore.domain.model;

public enum RaceSurface {
    ROAD("road"),
    TRAIL("trail"),
    TRACK("track");

    private final String dbValue;

    RaceSurface(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }

    public static RaceSurface fromDbValue(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Race surface must not be null");
        }
        for (RaceSurface surface : values()) {
            if (surface.dbValue.equalsIgnoreCase(value.trim())) {
                return surface;
            }
        }
        throw new IllegalArgumentException("Unknown race surface: " + value);
    }
}
