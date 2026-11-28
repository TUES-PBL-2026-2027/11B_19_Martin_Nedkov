package bg.runscore.dto;

import java.util.List;

public record RankingsResponseDto(
        String category,
        String categoryLabel,
        String gender,
        Integer year,
        List<RankingEntryDto> entries
) {
}
