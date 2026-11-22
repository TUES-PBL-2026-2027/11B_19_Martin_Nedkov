package bg.runscore.dto;

public record StravaSyncResponse(
        String runnerSlug,
        int activitiesScanned,
        int verifiedPrsSaved,
        String message
) {
}
