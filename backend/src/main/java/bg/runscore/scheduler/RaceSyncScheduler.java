package bg.runscore.scheduler;

import bg.runscore.service.RaceDiscoveryService;
import bg.runscore.service.SyncOrchestratorService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Background scheduler:
 * 1. Polls enabled live/result timing sources every 10s (when due).
 * 2. Runs automated Bulgarian race discovery every night at 03:00 (5kmrun, XLkmrun, Tracksport.Live).
 */
@Component
public class RaceSyncScheduler {

    private final SyncOrchestratorService syncOrchestratorService;
    private final RaceDiscoveryService raceDiscoveryService;

    public RaceSyncScheduler(
            SyncOrchestratorService syncOrchestratorService,
            RaceDiscoveryService raceDiscoveryService
    ) {
        this.syncOrchestratorService = syncOrchestratorService;
        this.raceDiscoveryService = raceDiscoveryService;
    }

    @Scheduled(fixedDelayString = "${app.sync.scheduler-delay-ms:10000}")
    public void pollEnabledSources() {
        syncOrchestratorService.runDueScheduledSyncs();
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Europe/Sofia")
    public void nightlyBulgarianRaceDiscovery() {
        raceDiscoveryService.discoverAndSyncAll(12, true, "scheduled");
    }

    @Scheduled(cron = "0 15 11,12,13 * * SAT", zone = "Europe/Sofia")
    public void saturdayPostRaceDiscovery() {
        raceDiscoveryService.discoverAndSyncAll(12, true, "scheduled");
    }
}
