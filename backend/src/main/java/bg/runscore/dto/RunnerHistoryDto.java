package bg.runscore.dto;

import bg.runscore.domain.model.RaceDistance;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record RunnerHistoryDto(
        UUID resultId,
        String raceSlug,
        String raceName,
        OffsetDateTime startDate,
        String distanceLabel,
        BigDecimal distanceKm,
        String bibNumber,
        String status,
        String finishTimeFormatted,
        String pacePerKm,
        Integer overallRank,
        Integer genderRank,
        String category,
        String rankingMode,
        BigDecimal distanceAchievedKm,
        Integer lapsCompleted
) {
    public RunnerHistoryDto(
            UUID resultId,
            String raceSlug,
            String raceName,
            OffsetDateTime startDate,
            String distanceLabel,
            BigDecimal distanceKm,
            String bibNumber,
            String status,
            String finishTimeFormatted,
            String pacePerKm,
            Integer overallRank,
            Integer genderRank,
            String category
    ) {
        this(resultId, raceSlug, raceName, startDate, distanceLabel, distanceKm,
                bibNumber, status, finishTimeFormatted, pacePerKm, overallRank, genderRank, category,
                RaceDistance.RANKING_TIME, null, null);
    }

    public RunnerHistoryDto(
            String raceSlug,
            String raceName,
            OffsetDateTime startDate,
            String distanceLabel,
            BigDecimal distanceKm,
            String bibNumber,
            String status,
            String finishTimeFormatted,
            String pacePerKm,
            Integer overallRank,
            Integer genderRank,
            String category
    ) {
        this(null, raceSlug, raceName, startDate, distanceLabel, distanceKm,
                bibNumber, status, finishTimeFormatted, pacePerKm, overallRank, genderRank, category,
                RaceDistance.RANKING_TIME, null, null);
    }
}
