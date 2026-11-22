package bg.runscore.controller;

import bg.runscore.dto.CreateSyncSourceRequest;
import bg.runscore.dto.SyncProviderDto;
import bg.runscore.dto.SyncRunDto;
import bg.runscore.dto.SyncSourceDto;
import bg.runscore.dto.ToggleSyncRequest;
import bg.runscore.service.SyncOrchestratorService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/sync")
public class SyncController {

    private final SyncOrchestratorService syncOrchestratorService;

    public SyncController(SyncOrchestratorService syncOrchestratorService) {
        this.syncOrchestratorService = syncOrchestratorService;
    }

    @GetMapping("/providers")
    public List<SyncProviderDto> listProviders() {
        return syncOrchestratorService.listProviders();
    }

    @GetMapping("/sources")
    public List<SyncSourceDto> listSources() {
        return syncOrchestratorService.listSources();
    }

    @PostMapping("/sources")
    @ResponseStatus(HttpStatus.CREATED)
    public SyncSourceDto createSource(@Valid @RequestBody CreateSyncSourceRequest request) {
        return syncOrchestratorService.createOrUpdateSource(request);
    }

    @PatchMapping("/sources/{id}/toggle")
    public SyncSourceDto toggleSource(
            @PathVariable UUID id,
            @RequestBody ToggleSyncRequest request
    ) {
        return syncOrchestratorService.toggleSource(id, request.enabled());
    }

    @PostMapping("/sources/{id}/run")
    public SyncRunDto triggerManualSync(@PathVariable UUID id) {
        return syncOrchestratorService.triggerSync(id, "manual");
    }

    @GetMapping("/runs")
    public List<SyncRunDto> listRecentRuns(@RequestParam(defaultValue = "20") int limit) {
        return syncOrchestratorService.listRecentRuns(limit);
    }
}
