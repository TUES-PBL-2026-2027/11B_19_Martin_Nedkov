package bg.runscore.domain.model;

public enum RaceSurface {
    ROAD("road"),
    TRAIL("trail"),
    TRACK("track"),
    CROSS_COUNTRY("cross_country");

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
        String normalized = value.trim().toLowerCase()
                .replace('-', '_')
                .replace(' ', '_');
        if ("xc".equals(normalized)) {
            return CROSS_COUNTRY;
        }
        for (RaceSurface surface : values()) {
            if (surface.dbValue.equalsIgnoreCase(normalized)) {
                return surface;
            }
        }
        throw new IllegalArgumentException("Unknown race surface: " + value);
    }
}
