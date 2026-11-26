package bg.runscore.dto;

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
        String category
) {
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
                bibNumber, status, finishTimeFormatted, pacePerKm, overallRank, genderRank, category);
    }
}
