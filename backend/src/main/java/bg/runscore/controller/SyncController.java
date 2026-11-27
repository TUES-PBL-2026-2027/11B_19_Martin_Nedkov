package bg.runscore.controller;

import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.dto.BackfillStatusDto;
import bg.runscore.dto.CreateSyncSourceRequest;
import bg.runscore.dto.DataQualityAuditDto;
import bg.runscore.dto.DiscoveryResponseDto;
import bg.runscore.dto.SyncProviderDto;
import bg.runscore.dto.SyncRunDto;
import bg.runscore.dto.SyncSourceDto;
import bg.runscore.dto.ToggleSyncRequest;
import bg.runscore.service.DataQualityAuditService;
import bg.runscore.service.RaceDiscoveryService;
import bg.runscore.service.SyncOrchestratorService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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
    private final RaceDiscoveryService raceDiscoveryService;
    private final DataQualityAuditService dataQualityAuditService;
    private final JwtTokenService jwtTokenService;

    public SyncController(
            SyncOrchestratorService syncOrchestratorService,
            RaceDiscoveryService raceDiscoveryService,
            DataQualityAuditService dataQualityAuditService,
            JwtTokenService jwtTokenService
    ) {
        this.syncOrchestratorService = syncOrchestratorService;
        this.raceDiscoveryService = raceDiscoveryService;
        this.dataQualityAuditService = dataQualityAuditService;
        this.jwtTokenService = jwtTokenService;
    }

    @GetMapping("/audit")
    public DataQualityAuditDto runDataQualityAudit(
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return dataQualityAuditService.runAudit();
    }

    @PostMapping("/discover")
    public DiscoveryResponseDto discoverBulgarianRaces(
            @RequestParam(defaultValue = "12") int maxEvents,
            @RequestParam(defaultValue = "true") boolean syncResults,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return raceDiscoveryService.discoverAndSyncAll(
                Math.min(Math.max(maxEvents, 1), 30),
                syncResults,
                "manual"
        );
    }

    @PostMapping("/backfill")
    public BackfillStatusDto backfillHistoricalArchive(
            @RequestParam(defaultValue = "3") int yearsBack,
            @RequestParam(defaultValue = "30") int maxEvents,
            @RequestParam(defaultValue = "true") boolean syncResults,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return raceDiscoveryService.startAsyncBackfill(
                Math.min(Math.max(yearsBack, 1), 5),
                Math.min(Math.max(maxEvents, 1), 60),
                syncResults,
                "manual"
        );
    }

    @GetMapping("/backfill/status")
    public BackfillStatusDto getBackfillStatus(
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return raceDiscoveryService.getBackfillStatus();
    }

    @GetMapping("/providers")
    public List<SyncProviderDto> listProviders(
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return syncOrchestratorService.listProviders();
    }

    @GetMapping("/sources")
    public List<SyncSourceDto> listSources(
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return syncOrchestratorService.listSources();
    }

    @PostMapping("/sources")
    @ResponseStatus(HttpStatus.CREATED)
    public SyncSourceDto createSource(
            @Valid @RequestBody CreateSyncSourceRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return syncOrchestratorService.createOrUpdateSource(request);
    }

    @PatchMapping("/sources/{id}/toggle")
    public SyncSourceDto toggleSource(
            @PathVariable UUID id,
            @RequestBody ToggleSyncRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return syncOrchestratorService.toggleSource(id, request.enabled());
    }

    @PostMapping("/sources/{id}/run")
    public SyncRunDto triggerManualSync(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return syncOrchestratorService.triggerSync(id, "manual");
    }

    @GetMapping("/runs")
    public List<SyncRunDto> listRecentRuns(
            @RequestParam(defaultValue = "20") int limit,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return syncOrchestratorService.listRecentRuns(limit);
    }
}
