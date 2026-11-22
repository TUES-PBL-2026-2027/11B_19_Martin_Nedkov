package bg.runscore.domain.sync;

import bg.runscore.domain.model.RaceTime;

import java.util.UUID;

public record ParsedSplitUpdate(
        UUID checkpointId,
        String bibNumber,
        RaceTime elapsedTime
) {
}
