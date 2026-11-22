package bg.runscore.dto;

public record StravaStatusDto(
        boolean configured,
        String authorizeUrlTemplate
) {
}
