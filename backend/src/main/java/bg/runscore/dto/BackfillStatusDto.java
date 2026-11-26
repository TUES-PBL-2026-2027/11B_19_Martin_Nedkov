package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Snapshot of the asynchronous historical archive backfill job so admins can
 * start a multi-year sync without hitting HTTP proxy timeouts and watch live progress.
 */
public record BackfillStatusDto(
        boolean running,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        int yearsBack,
        String currentSource,
        int sourcesCompleted,
        int totalSources,
        int racesDiscovered,
        int distancesSynced,
        int finishersImported,
        List<String> sourceSummaries,
        String errorMessage
) {
    public static BackfillStatusDto idle() {
        return new BackfillStatusDto(
                false,
                null,
                null,
                3,
                null,
                0,
                0,
                0,
                0,
                0,
                List.of(),
                null
        );
    }
}
