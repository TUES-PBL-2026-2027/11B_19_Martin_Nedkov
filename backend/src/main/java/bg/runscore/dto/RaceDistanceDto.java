package bg.runscore.dto;

import bg.runscore.domain.model.RaceDistance;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record RaceDistanceDto(
        UUID id,
        String label,
        BigDecimal distanceKm,
        int elevationGainM,
        int difficultyIndex,
        OffsetDateTime startTime,
        String rankingMode,
        Integer durationMinutes
) {
    public RaceDistanceDto(
            UUID id,
            String label,
            BigDecimal distanceKm,
            int elevationGainM,
            int difficultyIndex,
            OffsetDateTime startTime
    ) {
        this(id, label, distanceKm, elevationGainM, difficultyIndex, startTime, RaceDistance.RANKING_TIME, null);
    }
}
