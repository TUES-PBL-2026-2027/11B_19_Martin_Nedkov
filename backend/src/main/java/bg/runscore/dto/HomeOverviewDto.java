package bg.runscore.dto;

import java.util.List;

public record HomeOverviewDto(
        long totalRaces,
        long totalRunners,
        long totalResults,
        List<RaceSummaryDto> liveRaces,
        List<HomeRecentRaceDto> recentResults,
        List<RaceSummaryDto> upcomingRaces,
        List<HomeRecordHighlightDto> recordHighlights
) {
}
