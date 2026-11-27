package bg.runscore.domain.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

public class RaceDistance {

    public static final String RANKING_TIME = "time";
    public static final String RANKING_DISTANCE = "distance";

    private final UUID id;
    private final UUID raceId;
    private final String label;
    private final BigDecimal distanceKm;
    private final int elevationGainM;
    private final OffsetDateTime startTime;
    private final String rankingMode;
    private final Integer durationMinutes;

    public RaceDistance(
            UUID id,
            UUID raceId,
            String label,
            BigDecimal distanceKm,
            int elevationGainM,
            OffsetDateTime startTime
    ) {
        this(id, raceId, label, distanceKm, elevationGainM, startTime, RANKING_TIME, null);
    }

    public RaceDistance(
            UUID id,
            UUID raceId,
            String label,
            BigDecimal distanceKm,
            int elevationGainM,
            OffsetDateTime startTime,
            String rankingMode,
            Integer durationMinutes
    ) {
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("Distance label must not be blank");
        }
        if (distanceKm == null || distanceKm.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Distance km must be positive");
        }
        if (elevationGainM < 0) {
            throw new IllegalArgumentException("Elevation gain must not be negative");
        }
        this.id = Objects.requireNonNull(id, "id");
        this.raceId = Objects.requireNonNull(raceId, "raceId");
        this.label = label.trim();
        this.distanceKm = distanceKm;
        this.elevationGainM = elevationGainM;
        this.startTime = startTime;
        this.rankingMode = RANKING_DISTANCE.equalsIgnoreCase(rankingMode) ? RANKING_DISTANCE : RANKING_TIME;
        this.durationMinutes = durationMinutes;
    }

    public UUID getId() {
        return id;
    }

    public UUID getRaceId() {
        return raceId;
    }

    public String getLabel() {
        return label;
    }

    public BigDecimal getDistanceKm() {
        return distanceKm;
    }

    public int getElevationGainM() {
        return elevationGainM;
    }

    public OffsetDateTime getStartTime() {
        return startTime;
    }

    public String getRankingMode() {
        return rankingMode;
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public boolean isDistanceRanked() {
        return RANKING_DISTANCE.equals(rankingMode);
    }
}
