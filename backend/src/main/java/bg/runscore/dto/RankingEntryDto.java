package bg.runscore.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record RankingEntryDto(
        int rank,
        String runnerSlug,
        String runnerName,
        String gender,
        String club,
        String city,
        String bestRaceSlug,
        String bestRaceName,
        OffsetDateTime bestRaceDate,
        String distanceLabel,
        BigDecimal distanceKm,
        int elevationGainM,
        String surface,
        String finishTimeFormatted,
        String pacePerKm,
        double performancePct,
        int indexPoints,
        String tier,
        String oppositeGenderEquivFormatted,
        String targetDistanceLabel,
        String targetDistanceEquivFormatted,
        int racesLast3Years
) {
}
