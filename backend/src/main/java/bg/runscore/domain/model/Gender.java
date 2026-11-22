package bg.runscore.domain.model;

public enum Gender {
    M("M"),
    F("F"),
    OTHER("Other");

    private final String dbValue;

    Gender(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }

    public static Gender fromDbValue(String value) {
        if (value == null || value.isBlank()) {
            return OTHER;
        }
        String normalized = value.trim().toUpperCase();
        return switch (normalized) {
            case "M", "MALE", "М", "МЪЖ" -> M;
            case "F", "FEMALE", "Ж", "ЖЕНА" -> F;
            default -> OTHER;
        };
    }
}
