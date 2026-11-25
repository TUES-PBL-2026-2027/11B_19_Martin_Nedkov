package bg.runscore.controller;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.dto.ClaimRunnerRequest;
import bg.runscore.dto.CreatePersonalRecordRequest;
import bg.runscore.dto.CreateRunnerRequest;
import bg.runscore.dto.PrivacyUpdateRequest;
import bg.runscore.dto.RunnerProfileDto;
import bg.runscore.dto.RunnerSummaryDto;
import bg.runscore.dto.UpdateRunnerProfileRequest;
import bg.runscore.service.RunnerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/runners")
public class RunnerController {

    private final RunnerService runnerService;
    private final JwtTokenService jwtTokenService;

    public RunnerController(RunnerService runnerService, JwtTokenService jwtTokenService) {
        this.runnerService = runnerService;
        this.jwtTokenService = jwtTokenService;
    }

    @GetMapping
    public List<RunnerSummaryDto> searchRunners(@RequestParam(required = false) String q) {
        return runnerService.searchRunners(q);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RunnerProfileDto createRunner(
            @Valid @RequestBody CreateRunnerRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerService.createRunner(request, actor);
    }

    @GetMapping("/{slug}")
    public RunnerProfileDto getRunnerProfile(
            @PathVariable String slug,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        UUID viewerUserId = jwtTokenService.parseOptionalBearer(authorizationHeader)
                .map(AuthenticatedUser::userId)
                .orElse(null);
        return runnerService.getRunnerProfile(slug, viewerUserId);
    }

    @PostMapping("/{slug}/claim")
    public RunnerProfileDto claimRunner(
            @PathVariable String slug,
            @RequestBody(required = false) ClaimRunnerRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerService.claimRunner(slug, request, actor);
    }

    @PutMapping("/{slug}")
    public RunnerProfileDto updateProfile(
            @PathVariable String slug,
            @Valid @RequestBody UpdateRunnerProfileRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerService.updateProfile(slug, request, actor);
    }

    @PostMapping("/{slug}/prs")
    @ResponseStatus(HttpStatus.CREATED)
    public RunnerProfileDto addPersonalRecord(
            @PathVariable String slug,
            @Valid @RequestBody CreatePersonalRecordRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerService.addPersonalRecord(slug, request, actor);
    }

    @DeleteMapping("/{slug}/prs/{recordId}")
    public RunnerProfileDto deletePersonalRecord(
            @PathVariable String slug,
            @PathVariable UUID recordId,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerService.deletePersonalRecord(slug, recordId, actor);
    }

    @PatchMapping("/{slug}/privacy")
    public RunnerProfileDto updatePrivacy(
            @PathVariable String slug,
            @RequestBody PrivacyUpdateRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerService.updatePrivacy(slug, request.hidden(), actor);
    }
}
