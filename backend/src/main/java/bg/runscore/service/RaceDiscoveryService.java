package bg.runscore.service;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.discovery.RaceDiscoverySource;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.dto.CreateSyncSourceRequest;
import bg.runscore.dto.DiscoveryResponseDto;
import bg.runscore.dto.SyncRunDto;
import bg.runscore.dto.SyncSourceDto;
import bg.runscore.repository.RaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
        return runDiscovery(false, 1, maxEventsPerSource, syncResultsNow, triggerType);
    }

    public DiscoveryResponseDto backfillArchive(
            int yearsBack,
            int maxEventsPerSource,
            boolean syncResultsNow,
            String triggerType
    ) {
        return runDiscovery(true, yearsBack, maxEventsPerSource, syncResultsNow, triggerType);
    }

    private DiscoveryResponseDto runDiscovery(
            boolean historicalArchive,
            int yearsBack,
            int maxEventsPerSource,
            boolean syncResultsNow,
            String triggerType
    ) {
        int totalRaces = 0;
        int totalDistances = 0;
        int totalFinishers = 0;
        List<String> summaries = new ArrayList<>();

        for (RaceDiscoverySource source : discoverySources) {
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
                            if (race.status() == RaceStatus.COMPLETED && raceRepository.hasFinishedResults(distanceId)) {
                                continue; // Already imported official results for this completed edition
                            }
                            SyncRunDto run = syncOrchestratorService.triggerSync(syncSource.id(), triggerType);
                            if ("success".equalsIgnoreCase(run.status())) {
                                sourceFinishers += run.recordsProcessed();
                                totalFinishers += run.recordsProcessed();
                            }
                        }
                    }
                }

                String summary = source.getDisplayName() + ": " + sourceRaces + " races"
                        + (sourceFinishers > 0 ? " (" + sourceFinishers + " finishers synced)" : "");
                summaries.add(summary);
                log.info("[Discovery] {}", summary);
            } catch (Exception ex) {
                String err = source.getDisplayName() + ": failed (" + ex.getMessage() + ")";
                summaries.add(err);
                log.warn("[Discovery] {}", err);
            }
        }

        return new DiscoveryResponseDto(totalRaces, totalDistances, totalFinishers, summaries);
    }
}
