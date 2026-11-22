package bg.runscore.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record LiveStandingDto(
        int liveRank,
        String bibNumber,
        String runnerName,
        String gender,
        String club,
        String status,
        String distanceLabel,
        String lastCheckpointName,
        BigDecimal lastCheckpointKm,
        long elapsedMs,
        String elapsedFormatted,
        String currentPacePerKm,
        OffsetDateTime recordedAt
) {
}
