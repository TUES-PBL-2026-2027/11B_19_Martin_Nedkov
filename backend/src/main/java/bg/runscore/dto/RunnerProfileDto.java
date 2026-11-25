package bg.runscore.dto;

import java.util.List;
import java.util.UUID;

public record RunnerProfileDto(
        UUID id,
        String slug,
        String displayName,
        String gender,
        Integer birthYear,
        String city,
        String club,
        String bio,
        boolean hidden,
        boolean claimed,
        boolean ownedByCurrentUser,
        boolean stravaConnected,
        Long stravaAthleteId,
        Double performanceIndexPct,
        Integer performanceIndexPoints,
        String performanceTier,
        List<RunnerPbDto> personalBests,
        List<RunnerHistoryDto> raceHistory
) {
}
