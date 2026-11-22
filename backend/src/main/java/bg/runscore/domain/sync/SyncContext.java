package bg.runscore.domain.sync;

import bg.runscore.domain.model.Checkpoint;
import bg.runscore.dto.LiveStandingDto;

import java.util.List;
import java.util.UUID;

public record SyncContext(
        UUID syncSourceId,
        String raceSlug,
        UUID raceDistanceId,
        String sourceUrl,
        List<Checkpoint> checkpoints,
        List<LiveStandingDto> currentLiveStandings
) {
}
