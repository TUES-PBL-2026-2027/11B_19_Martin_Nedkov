package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record RaceSummaryDto(
        UUID id,
        String slug,
        String name,
        String city,
        String region,
        OffsetDateTime startDate,
        String surface,
        String surfaceBadge,
        String status,
        String organizerName,
        int maxDifficultyIndex,
        String seriesSlug,
        String seriesName,
        int editionYear,
        int editionsCount,
        List<RaceDistanceDto> distances
) {
}
