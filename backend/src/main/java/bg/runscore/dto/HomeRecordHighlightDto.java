package bg.runscore.dto;

public record HomeRecordHighlightDto(
        String categoryKey,
        String categoryLabel,
        String menRunnerName,
        String menRunnerSlug,
        String menTimeFormatted,
        String menRaceName,
        String womenRunnerName,
        String womenRunnerSlug,
        String womenTimeFormatted,
        String womenRaceName
) {
}
