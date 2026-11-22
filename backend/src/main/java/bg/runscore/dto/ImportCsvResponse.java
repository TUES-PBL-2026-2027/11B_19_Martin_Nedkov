package bg.runscore.dto;

public record ImportCsvResponse(
        String raceSlug,
        int rowsProcessed,
        int runnersCreated,
        int resultsUpserted
) {
}
