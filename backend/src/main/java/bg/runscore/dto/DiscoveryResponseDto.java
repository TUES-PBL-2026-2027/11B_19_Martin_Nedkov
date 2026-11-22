package bg.runscore.dto;

import java.util.List;

public record DiscoveryResponseDto(
        int racesDiscovered,
        int distancesSynced,
        int finishersImported,
        List<String> sourceSummaries
) {
}
