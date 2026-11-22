package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SyncRunDto(
        UUID id,
        UUID syncSourceId,
        String raceSlug,
        String raceName,
        String distanceLabel,
        String providerKey,
        String triggerType,
        String status,
        int recordsProcessed,
        String message,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt
) {
}
