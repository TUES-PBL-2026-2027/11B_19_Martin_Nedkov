package bg.runscore.repository;

import bg.runscore.dto.CreateSyncSourceRequest;
import bg.runscore.dto.SyncRunDto;
import bg.runscore.dto.SyncSourceDto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SyncRepository {

    List<SyncSourceDto> findAllSources();

    List<SyncSourceDto> findDueEnabledSources();

    Optional<SyncSourceDto> findSourceById(UUID sourceId);

    SyncSourceDto createOrUpdateSource(CreateSyncSourceRequest request);

    void updateEnabled(UUID sourceId, boolean enabled);

    void markLastSyncedAt(UUID sourceId, OffsetDateTime syncedAt);

    SyncRunDto recordRun(
            UUID syncSourceId,
            String triggerType,
            String status,
            int recordsProcessed,
            String message,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt
    );

    List<SyncRunDto> findRecentRuns(int limit);

    List<SyncSourceDto> findCompletedSourcesWithoutResults();

    List<SyncSourceDto> findNationalityCapableCompletedSources();
}
