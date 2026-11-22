package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SyncSourceDto(
        UUID id,
        UUID raceDistanceId,
        String raceSlug,
        String raceName,
        String distanceLabel,
        String providerKey,
        String sourceUrl,
        boolean enabled,
        int pollIntervalSeconds,
        OffsetDateTime lastSyncedAt
) {
}
