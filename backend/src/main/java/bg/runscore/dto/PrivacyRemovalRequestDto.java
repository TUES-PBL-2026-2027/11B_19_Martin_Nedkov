package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record PrivacyRemovalRequestDto(
        UUID id,
        UUID runnerId,
        String runnerSlug,
        String runnerName,
        String requesterName,
        String requesterEmail,
        String reason,
        String status,
        String reviewerNote,
        OffsetDateTime createdAt,
        OffsetDateTime reviewedAt
) {
}
