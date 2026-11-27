package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record DataQualityAuditDto(
        OffsetDateTime generatedAt,
        int totalIssues,
        int fastPaceCount,
        int slowPaceCount,
        int mixedSpreadCount,
        int emptyCompletedCount,
        int duplicateEditionCount,
        List<AuditIssueDto> issues
) {
    public record AuditIssueDto(
            String category,
            String severity,
            String raceSlug,
            String raceName,
            String distanceLabel,
            String surface,
            int finishersCount,
            String detail
    ) {
    }
}
