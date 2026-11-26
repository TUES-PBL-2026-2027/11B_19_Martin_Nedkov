package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ClaimRequestDto(
        UUID id,
        UUID runnerId,
        String runnerSlug,
        String runnerName,
        UUID userId,
        String requesterEmail,
        String requesterDisplayName,
        String method,
        String status,
        String proofSummary,
        String reviewerNote,
        OffsetDateTime createdAt,
        OffsetDateTime reviewedAt
) {
}
