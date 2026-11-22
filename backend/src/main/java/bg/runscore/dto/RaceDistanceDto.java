package bg.runscore.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record RaceDistanceDto(
        UUID id,
        String label,
        BigDecimal distanceKm,
        int elevationGainM,
        int difficultyIndex,
        OffsetDateTime startTime
) {
}
