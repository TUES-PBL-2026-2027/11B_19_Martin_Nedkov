package bg.runscore.dto;

import java.math.BigDecimal;

public record CourseRecordDto(
        String distanceLabel,
        BigDecimal distanceKm,
        String gender,
        String runnerSlug,
        String runnerName,
        String finishTimeFormatted,
        String pacePerKm,
        int editionYear,
        String raceSlug
) {
}
