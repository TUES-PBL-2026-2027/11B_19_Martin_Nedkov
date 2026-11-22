package bg.runscore.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record LeaderboardEntryDto(
        UUID resultId,
        UUID runnerId,
        String runnerSlug,
        String bibNumber,
        String runnerName,
        String gender,
        String club,
        String category,
        String status,
        String distanceLabel,
        BigDecimal distanceKm,
        Long finishTimeMs,
        String finishTimeFormatted,
        String pacePerKm,
        Integer overallRank,
        Integer genderRank,
        Integer categoryRank
) {
}
