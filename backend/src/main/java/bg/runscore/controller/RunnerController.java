package bg.runscore.controller;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.dto.ClaimRequestDto;
import bg.runscore.dto.ClaimRunnerRequest;
import bg.runscore.dto.CreatePersonalRecordRequest;
import bg.runscore.dto.CreateRunnerRequest;
import bg.runscore.dto.GpxClaimRequest;
import bg.runscore.dto.ManualClaimRequest;
import bg.runscore.dto.PrivacyRemovalRequestDto;
import bg.runscore.dto.PrivacyRemovalRequestPayload;
import bg.runscore.dto.PrivacyUpdateRequest;
import bg.runscore.dto.ReviewClaimRequest;
import bg.runscore.dto.ReviewPrivacyRemovalRequest;
import bg.runscore.dto.RunnerDirectoryPageDto;
import bg.runscore.dto.RunnerProfileDto;
import bg.runscore.dto.RunnerSummaryDto;
import bg.runscore.dto.UpdateRunnerProfileRequest;
import bg.runscore.service.PrivacyRequestService;
import bg.runscore.service.RunnerClaimService;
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
    private final RunnerClaimService runnerClaimService;
    private final PrivacyRequestService privacyRequestService;
    private final JwtTokenService jwtTokenService;

    public RunnerController(
            RunnerService runnerService,
            RunnerClaimService runnerClaimService,
            PrivacyRequestService privacyRequestService,
            JwtTokenService jwtTokenService
    ) {
        this.runnerService = runnerService;
        this.runnerClaimService = runnerClaimService;
        this.privacyRequestService = privacyRequestService;
        this.jwtTokenService = jwtTokenService;
    }

    @GetMapping
    public List<RunnerSummaryDto> searchRunners(@RequestParam(required = false) String q) {
        return runnerService.searchRunners(q);
    }

    @GetMapping("/directory")
    public RunnerDirectoryPageDto getDirectory(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String city,
            @RequestParam(defaultValue = "false") boolean claimedOnly,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "24") int pageSize
    ) {
        return runnerService.getDirectory(q, gender, city, claimedOnly, page, pageSize);
    }

    @GetMapping("/claim-requests")
    public List<ClaimRequestDto> listClaimRequests(
            @RequestParam(defaultValue = "pending") String status,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return runnerClaimService.listClaimRequests(status);
    }

    @PostMapping("/claim-requests/{claimId}/review")
    public ClaimRequestDto reviewClaimRequest(
            @PathVariable UUID claimId,
            @Valid @RequestBody ReviewClaimRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser reviewer = jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return runnerClaimService.reviewClaimRequest(claimId, request, reviewer);
    }

    @GetMapping("/privacy-requests")
    public List<PrivacyRemovalRequestDto> listPrivacyRemovalRequests(
            @RequestParam(defaultValue = "pending") String status,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return privacyRequestService.listPrivacyRemovalRequests(status);
    }

    @PostMapping("/privacy-requests/{requestId}/review")
    public PrivacyRemovalRequestDto reviewPrivacyRemovalRequest(
            @PathVariable UUID requestId,
            @Valid @RequestBody ReviewPrivacyRemovalRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser reviewer = jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return privacyRequestService.reviewPrivacyRemovalRequest(requestId, request, reviewer);
    }

    @PostMapping("/{slug}/privacy-request")
    @ResponseStatus(HttpStatus.CREATED)
    public PrivacyRemovalRequestDto submitPrivacyRemovalRequest(
            @PathVariable String slug,
            @Valid @RequestBody PrivacyRemovalRequestPayload request
    ) {
        return privacyRequestService.submitPrivacyRemovalRequest(slug, request);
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
        return runnerClaimService.claimRunner(slug, request, actor);
    }

    @PostMapping("/{slug}/claim-gpx")
    public RunnerProfileDto claimRunnerWithGpx(
            @PathVariable String slug,
            @Valid @RequestBody GpxClaimRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerClaimService.claimRunnerWithGpx(slug, request, actor);
    }

    @PostMapping("/{slug}/claim-request")
    @ResponseStatus(HttpStatus.CREATED)
    public RunnerProfileDto submitManualClaimRequest(
            @PathVariable String slug,
            @Valid @RequestBody ManualClaimRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerClaimService.submitManualClaimRequest(slug, request, actor);
    }

    @PostMapping("/{slug}/results/{resultId}/unlink")
    public RunnerProfileDto unlinkResultFromProfile(
            @PathVariable String slug,
            @PathVariable UUID resultId,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return runnerService.unlinkResultFromProfile(slug, resultId, actor);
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
