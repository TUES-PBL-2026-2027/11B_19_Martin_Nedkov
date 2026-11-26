package bg.runscore.dto;

import java.util.List;

public record RunnerDirectoryPageDto(
        List<RunnerSummaryDto> items,
        int page,
        int pageSize,
        long totalItems,
        int totalPages,
        List<String> topCities
) {
}
