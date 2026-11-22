package bg.runscore.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record CheckpointDto(
        UUID id,
        UUID raceDistanceId,
        String name,
        BigDecimal distanceKm,
        int orderIndex
) {
}
