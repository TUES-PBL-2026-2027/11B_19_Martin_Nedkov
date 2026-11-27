package bg.runscore.dto;

import bg.runscore.domain.model.RaceDistance;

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
        Integer categoryRank,
        String rankingMode,
        BigDecimal distanceAchievedKm,
        Integer lapsCompleted
) {
    public LeaderboardEntryDto(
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
        this(resultId, runnerId, runnerSlug, bibNumber, runnerName, gender, club, category, status,
                distanceLabel, distanceKm, finishTimeMs, finishTimeFormatted, pacePerKm,
                overallRank, genderRank, categoryRank, RaceDistance.RANKING_TIME, null, null);
    }
}
