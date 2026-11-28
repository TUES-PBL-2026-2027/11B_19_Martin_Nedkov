package bg.runscore.dto;

import java.time.OffsetDateTime;

public record HomeRecentRaceDto(
        String slug,
        String name,
        String city,
        OffsetDateTime startDate,
        String surface,
        String surfaceBadge,
        String primaryDistanceLabel,
        int finishersCount,
        String menWinnerName,
        String menWinnerSlug,
        String menWinnerTime,
        String womenWinnerName,
        String womenWinnerSlug,
        String womenWinnerTime
) {
}
