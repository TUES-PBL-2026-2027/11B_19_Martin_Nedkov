package bg.runscore.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record RunnerHistoryDto(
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
}
