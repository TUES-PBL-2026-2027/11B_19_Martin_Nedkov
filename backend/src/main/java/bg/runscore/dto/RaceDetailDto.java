package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record RaceDetailDto(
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
        String websiteUrl,
        String registrationUrl,
        String timingSourceUrl,
        int maxDifficultyIndex,
        List<RaceDistanceDto> distances,
        List<CheckpointDto> checkpoints
) {
}
