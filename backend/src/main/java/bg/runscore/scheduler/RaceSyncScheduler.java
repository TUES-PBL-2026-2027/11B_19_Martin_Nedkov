package bg.runscore.scheduler;

import bg.runscore.service.SyncOrchestratorService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Background scheduler polling enabled timing feed sources automatically.
 */
@Component
public class RaceSyncScheduler {

    private final SyncOrchestratorService syncOrchestratorService;

    public RaceSyncScheduler(SyncOrchestratorService syncOrchestratorService) {
        this.syncOrchestratorService = syncOrchestratorService;
    }

    @Scheduled(fixedDelayString = "${app.sync.scheduler-delay-ms:10000}")
    public void pollEnabledSources() {
        syncOrchestratorService.runDueScheduledSyncs();
    }
}
