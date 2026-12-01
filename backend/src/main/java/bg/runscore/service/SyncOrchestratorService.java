package bg.runscore.service;

import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.sync.ParsedSplitUpdate;
import bg.runscore.domain.sync.SyncContext;
import bg.runscore.domain.sync.SyncPayload;
import bg.runscore.domain.sync.TimingFeedProvider;
import bg.runscore.dto.CreateSyncSourceRequest;
import bg.runscore.dto.LiveStandingDto;
import bg.runscore.dto.RecordSplitRequest;
import bg.runscore.dto.SyncProviderDto;
import bg.runscore.dto.SyncRunDto;
import bg.runscore.dto.SyncSourceDto;
import bg.runscore.repository.RaceRepository;
import bg.runscore.repository.ResultRepository;
import bg.runscore.repository.SyncRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Coordinates automated & manual timing feed synchronization using injected
 * {@link TimingFeedProvider} adapters (Open/Closed + Dependency Inversion Principles).
 */
@Service
public class SyncOrchestratorService {

    private static final Logger log = LoggerFactory.getLogger(SyncOrchestratorService.class);

    private final SyncRepository syncRepository;
    private final RaceRepository raceRepository;
    private final ResultRepository resultRepository;
    private final TimingService timingService;
    private final Map<String, TimingFeedProvider> providersByKey;

    public SyncOrchestratorService(
            SyncRepository syncRepository,
            RaceRepository raceRepository,
            ResultRepository resultRepository,
            TimingService timingService,
            List<TimingFeedProvider> providers
    ) {
        this.syncRepository = syncRepository;
        this.raceRepository = raceRepository;
        this.resultRepository = resultRepository;
        this.timingService = timingService;
        this.providersByKey = providers.stream()
                .collect(Collectors.toMap(TimingFeedProvider::getProviderKey, Function.identity()));
    }

    public List<SyncProviderDto> listProviders() {
        return providersByKey.values().stream()
                .map(p -> new SyncProviderDto(
                        p.getProviderKey(),
                        p.getDisplayName(),
                        p.getDescription(),
                        p.requiresSourceUrl()
                ))
                .toList();
    }

    public List<SyncSourceDto> listSources() {
        return syncRepository.findAllSources();
    }

    public List<SyncRunDto> listRecentRuns(int limit) {
        return syncRepository.findRecentRuns(Math.min(Math.max(limit, 1), 100));
    }

    public SyncSourceDto createOrUpdateSource(CreateSyncSourceRequest request) {
        TimingFeedProvider provider = providersByKey.get(request.providerKey().trim());
        if (provider == null) {
            throw new IllegalArgumentException("Unknown timing provider: " + request.providerKey());
        }
        if (provider.requiresSourceUrl() && (request.sourceUrl() == null || request.sourceUrl().isBlank())) {
            throw new IllegalArgumentException("Provider '" + provider.getDisplayName() + "' requires a sourceUrl");
        }
        if (raceRepository.findDistanceById(request.raceDistanceId()).isEmpty()) {
            throw new ResourceNotFoundException("Race distance not found: " + request.raceDistanceId());
        }
        return syncRepository.createOrUpdateSource(request);
    }

    public SyncSourceDto toggleSource(UUID sourceId, boolean enabled) {
        syncRepository.findSourceById(sourceId)
                .orElseThrow(() -> new ResourceNotFoundException("Sync source not found: " + sourceId));
        syncRepository.updateEnabled(sourceId, enabled);
        return syncRepository.findSourceById(sourceId).orElseThrow();
    }

    public SyncRunDto triggerSync(UUID sourceId, String triggerType) {
        SyncSourceDto source = syncRepository.findSourceById(sourceId)
                .orElseThrow(() -> new ResourceNotFoundException("Sync source not found: " + sourceId));
        return executeSync(source, triggerType);
    }

    public void runDueScheduledSyncs() {
        List<SyncSourceDto> dueSources = syncRepository.findDueEnabledSources();
        for (SyncSourceDto source : dueSources) {
            executeSync(source, "scheduled");
        }
    }

    public int resyncEmptyCompletedSources() {
        List<SyncSourceDto> emptySources = syncRepository.findCompletedSourcesWithoutResults();
        int totalSynced = 0;
        for (SyncSourceDto source : emptySources) {
            try {
                SyncRunDto run = executeSync(source, "scheduled");
                if ("success".equalsIgnoreCase(run.status())) {
                    totalSynced += run.recordsProcessed();
                }
            } catch (Exception ex) {
                log.warn("[AutoResync] Failed resyncing {} ({}): {}",
                        source.raceName(), source.distanceLabel(), ex.getMessage());
            }
        }
        return totalSynced;
    }

    public int backfillRunnerNationalities() {
        List<SyncSourceDto> sources = syncRepository.findNationalityCapableCompletedSources();
        int totalUpdated = 0;
        for (SyncSourceDto source : sources) {
            TimingFeedProvider provider = providersByKey.get(source.providerKey());
            if (provider == null) {
                continue;
            }
            try {
                SyncContext context = new SyncContext(
                        source.id(),
                        source.raceSlug(),
                        source.raceDistanceId(),
                        source.sourceUrl(),
                        List.of(),
                        List.of()
                );
                SyncPayload payload = provider.fetchUpdates(context);
                if (!payload.finalResults().isEmpty()) {
                    int updated = timingService.backfillNationalities(payload.finalResults());
                    totalUpdated += updated;
                    log.info("[NationalityBackfill] {} ({}) -> tagged {} runner nationalities",
                            source.raceName(), source.distanceLabel(), updated);
                }
            } catch (Exception ex) {
                log.warn("[NationalityBackfill] Failed syncing {} ({}): {}",
                        source.raceName(), source.distanceLabel(), ex.getMessage());
            }
        }
        return totalUpdated;
    }

    private SyncRunDto executeSync(SyncSourceDto source, String triggerType) {
        OffsetDateTime startedAt = OffsetDateTime.now();
        TimingFeedProvider provider = providersByKey.get(source.providerKey());
        if (provider == null) {
            return syncRepository.recordRun(
                    source.id(), triggerType, "failed", 0,
                    "No provider registered for key: " + source.providerKey(),
                    startedAt, OffsetDateTime.now()
            );
        }

        try {
            Race race = raceRepository.findBySlug(source.raceSlug())
                    .orElseThrow(() -> new ResourceNotFoundException("Race not found: " + source.raceSlug()));

            List<Checkpoint> checkpoints = raceRepository.findCheckpointsByRaceId(race.getId()).stream()
                    .filter(cp -> cp.getRaceDistanceId().equals(source.raceDistanceId()))
                    .toList();

            List<LiveStandingDto> liveStandings = resultRepository.findLiveStandings(
                    source.raceSlug(), source.raceDistanceId()
            );

            SyncContext context = new SyncContext(
                    source.id(),
                    source.raceSlug(),
                    source.raceDistanceId(),
                    source.sourceUrl(),
                    checkpoints,
                    liveStandings
            );

            SyncPayload payload = provider.fetchUpdates(context);

            if (!payload.finalResults().isEmpty()) {
                timingService.importParsedRows(source.raceSlug(), source.raceDistanceId(), payload.finalResults(), true);
            }

            for (ParsedSplitUpdate split : payload.liveSplits()) {
                timingService.recordLiveSplit(
                        source.raceSlug(),
                        new RecordSplitRequest(
                                split.checkpointId(),
                                split.bibNumber(),
                                split.elapsedTime().formatClock()
                        )
                );
            }

            OffsetDateTime finishedAt = OffsetDateTime.now();
            syncRepository.markLastSyncedAt(source.id(), finishedAt);

            String status = payload.totalRecords() > 0 ? "success" : "skipped";
            log.info("[Sync:{}] {} ({}) -> {} ({} records): {}",
                    triggerType, source.raceName(), source.providerKey(),
                    status, payload.totalRecords(), payload.summaryMessage());

            return syncRepository.recordRun(
                    source.id(),
                    triggerType,
                    status,
                    payload.totalRecords(),
                    payload.summaryMessage(),
                    startedAt,
                    finishedAt
            );
        } catch (Exception ex) {
            OffsetDateTime finishedAt = OffsetDateTime.now();
            syncRepository.markLastSyncedAt(source.id(), finishedAt);
            log.warn("[Sync:{}] {} ({}) failed: {}",
                    triggerType, source.raceName(), source.providerKey(), ex.getMessage());

            return syncRepository.recordRun(
                    source.id(),
                    triggerType,
                    "failed",
                    0,
                    ex.getMessage(),
                    startedAt,
                    finishedAt
            );
        }
    }
}
