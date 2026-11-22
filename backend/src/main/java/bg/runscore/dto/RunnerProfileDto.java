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
        boolean hidden,
        List<RunnerPbDto> personalBests,
        List<RunnerHistoryDto> raceHistory
) {
}
