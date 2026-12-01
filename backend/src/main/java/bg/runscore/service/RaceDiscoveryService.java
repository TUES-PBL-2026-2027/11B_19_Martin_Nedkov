package bg.runscore.service;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.discovery.RaceDiscoverySource;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.dto.BackfillStatusDto;
import bg.runscore.dto.CreateSyncSourceRequest;
import bg.runscore.dto.DiscoveryResponseDto;
import bg.runscore.dto.SyncRunDto;
import bg.runscore.dto.SyncSourceDto;
import bg.runscore.repository.RaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Orchestrates automated Bulgarian race calendar & result discovery across all
 * registered {@link RaceDiscoverySource} implementations.
 */
@Service
public class RaceDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(RaceDiscoveryService.class);

    private final List<RaceDiscoverySource> discoverySources;
    private final RaceRepository raceRepository;
    private final SyncOrchestratorService syncOrchestratorService;

    private final AtomicBoolean backfillRunning = new AtomicBoolean(false);
    private volatile BackfillStatusDto latestBackfillStatus = BackfillStatusDto.idle();

    public RaceDiscoveryService(
            List<RaceDiscoverySource> discoverySources,
            RaceRepository raceRepository,
            SyncOrchestratorService syncOrchestratorService
    ) {
        this.discoverySources = discoverySources;
        this.raceRepository = raceRepository;
        this.syncOrchestratorService = syncOrchestratorService;
    }

    public DiscoveryResponseDto discoverAndSyncAll(int maxEventsPerSource, boolean syncResultsNow, String triggerType) {
        return runDiscovery(false, 1, maxEventsPerSource, syncResultsNow, triggerType, false, null);
    }

    public DiscoveryResponseDto backfillArchive(
            int yearsBack,
            int maxEventsPerSource,
            boolean syncResultsNow,
            String triggerType
    ) {
        return runDiscovery(true, yearsBack, maxEventsPerSource, syncResultsNow, triggerType, false, null);
    }

    public BackfillStatusDto getBackfillStatus() {
        return latestBackfillStatus;
    }

    /**
     * Starts a 3-year historical archive backfill asynchronously on a background thread
     * so the HTTP request returns immediately (avoiding reverse-proxy timeouts) while
     * updating {@link #getBackfillStatus()} continuously.
     */
    public BackfillStatusDto startAsyncBackfill(
            int yearsBack,
            int maxEventsPerSource,
            boolean syncResultsNow,
            String triggerType
    ) {
        if (!backfillRunning.compareAndSet(false, true)) {
            return latestBackfillStatus;
        }

        OffsetDateTime startedAt = OffsetDateTime.now();
        BackfillStatusDto initial = new BackfillStatusDto(
                true,
                startedAt,
                null,
                yearsBack,
                "Initializing archive scan...",
                0,
                discoverySources.size(),
                0,
                0,
                0,
                List.of(),
                null
        );
        latestBackfillStatus = initial;

        CompletableFuture.runAsync(() -> {
            try {
                DiscoveryResponseDto result = runDiscovery(
                        true,
                        yearsBack,
                        maxEventsPerSource,
                        syncResultsNow,
                        triggerType,
                        true,
                        startedAt
                );
                latestBackfillStatus = new BackfillStatusDto(
                        false,
                        startedAt,
                        OffsetDateTime.now(),
                        yearsBack,
                        null,
                        discoverySources.size(),
                        discoverySources.size(),
                        result.racesDiscovered(),
                        result.distancesSynced(),
                        result.finishersImported(),
                        List.copyOf(result.sourceSummaries()),
                        null
                );
                log.info("[Backfill] Completed {}-year archive backfill: {} races, {} distances, {} finishers.",
                        yearsBack, result.racesDiscovered(), result.distancesSynced(), result.finishersImported());
            } catch (Exception ex) {
                log.warn("[Backfill] Historical archive backfill failed: {}", ex.getMessage(), ex);
                BackfillStatusDto prev = latestBackfillStatus;
                latestBackfillStatus = new BackfillStatusDto(
                        false,
                        startedAt,
                        OffsetDateTime.now(),
                        yearsBack,
                        null,
                        prev.sourcesCompleted(),
                        discoverySources.size(),
                        prev.racesDiscovered(),
                        prev.distancesSynced(),
                        prev.finishersImported(),
                        prev.sourceSummaries(),
                        ex.getMessage() != null ? ex.getMessage() : "Backfill failed"
                );
            } finally {
                backfillRunning.set(false);
            }
        });

        return initial;
    }

    private DiscoveryResponseDto runDiscovery(
            boolean historicalArchive,
            int yearsBack,
            int maxEventsPerSource,
            boolean syncResultsNow,
            String triggerType,
            boolean trackBackfillProgress,
            OffsetDateTime backfillStartedAt
    ) {
        int totalRaces = 0;
        int totalDistances = 0;
        int totalFinishers = 0;
        int sourcesCompleted = 0;
        List<String> summaries = new ArrayList<>();

        for (RaceDiscoverySource source : discoverySources) {
            if (trackBackfillProgress) {
                latestBackfillStatus = new BackfillStatusDto(
                        true,
                        backfillStartedAt,
                        null,
                        yearsBack,
                        "Scanning " + source.getDisplayName() + "...",
                        sourcesCompleted,
                        discoverySources.size(),
                        totalRaces,
                        totalDistances,
                        totalFinishers,
                        List.copyOf(summaries),
                        null
                );
            }

            try {
                List<DiscoveredRace> discoveredRaces = historicalArchive
                        ? source.discoverHistoricalArchive(yearsBack, maxEventsPerSource)
                        : source.discoverRaces(maxEventsPerSource);
                int sourceRaces = 0;
                int sourceFinishers = 0;

                for (DiscoveredRace race : discoveredRaces) {
                    Map<String, UUID> distanceIds = raceRepository.upsertDiscoveredRace(race);
                    sourceRaces++;
                    totalRaces++;
                    totalDistances += distanceIds.size();

                    for (DiscoveredRace.DiscoveredDistance dist : race.distances()) {
                        if (dist.feedProviderKey() == null || dist.feedSourceUrl() == null) {
                            continue;
                        }
                        UUID distanceId = distanceIds.get(dist.label());
                        if (distanceId == null) continue;

                        SyncSourceDto syncSource = syncOrchestratorService.createOrUpdateSource(
                                new CreateSyncSourceRequest(
                                        distanceId,
                                        dist.feedProviderKey(),
                                        dist.feedSourceUrl(),
                                        false,
                                        600
                                )
                        );

                        if (syncResultsNow) {
                            boolean withinPostRaceWindow = race.startDate() != null
                                    && race.startDate().isAfter(OffsetDateTime.now().minusDays(7));
                            if (race.status() == RaceStatus.COMPLETED
                                    && !withinPostRaceWindow
                                    && raceRepository.hasFinishedResults(distanceId)) {
                                continue; // Historical completed edition already imported
                            }
                            SyncRunDto run = syncOrchestratorService.triggerSync(syncSource.id(), triggerType);
                            if ("success".equalsIgnoreCase(run.status())) {
                                sourceFinishers += run.recordsProcessed();
                                totalFinishers += run.recordsProcessed();
                            }
                        }
                    }

                    if (trackBackfillProgress && (sourceRaces == 1 || sourceRaces % 5 == 0)) {
                        latestBackfillStatus = new BackfillStatusDto(
                                true,
                                backfillStartedAt,
                                null,
                                yearsBack,
                                source.getDisplayName() + " (" + sourceRaces + "/" + discoveredRaces.size() + ")",
                                sourcesCompleted,
                                discoverySources.size(),
                                totalRaces,
                                totalDistances,
                                totalFinishers,
                                List.copyOf(summaries),
                                null
                        );
                    }
                }

                String summary = source.getDisplayName() + ": " + sourceRaces + " races"
                        + (sourceFinishers > 0 ? " (" + sourceFinishers + " new results synced)" : "");
                summaries.add(summary);
                log.info("[Discovery] {}", summary);
            } catch (Exception ex) {
                String err = source.getDisplayName() + ": failed (" + ex.getMessage() + ")";
                summaries.add(err);
                log.warn("[Discovery] {}", err);
            }

            sourcesCompleted++;
            if (trackBackfillProgress) {
                latestBackfillStatus = new BackfillStatusDto(
                        true,
                        backfillStartedAt,
                        null,
                        yearsBack,
                        "Completed " + source.getDisplayName(),
                        sourcesCompleted,
                        discoverySources.size(),
                        totalRaces,
                        totalDistances,
                        totalFinishers,
                        List.copyOf(summaries),
                        null
                );
            }
        }

        return new DiscoveryResponseDto(totalRaces, totalDistances, totalFinishers, summaries);
    }
}
