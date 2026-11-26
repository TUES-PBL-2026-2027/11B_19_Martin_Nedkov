package bg.runscore.dto;

import java.util.UUID;

public record RunnerSummaryDto(
        UUID id,
        String slug,
        String displayName,
        String gender,
        Integer birthYear,
        String city,
        String club,
        boolean hidden,
        boolean claimed,
        int racesCount
) {
}
