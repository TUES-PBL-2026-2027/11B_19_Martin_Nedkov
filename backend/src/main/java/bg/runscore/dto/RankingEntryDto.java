package bg.runscore.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record RankingEntryDto(
        int rank,
        String runnerSlug,
        String runnerName,
        String gender,
        Integer birthYear,
        String club,
        String city,
        String raceSlug,
        String raceName,
        String distanceLabel,
        BigDecimal distanceKm,
        long finishTimeMs,
        String finishTimeFormatted,
        String pacePerKm,
        OffsetDateTime achievedDate,
        int editionYear
) {
}
