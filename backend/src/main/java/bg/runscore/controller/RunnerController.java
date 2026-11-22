package bg.runscore.controller;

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

    public RunnerController(RunnerService runnerService) {
        this.runnerService = runnerService;
    }

    @GetMapping
    public List<RunnerSummaryDto> searchRunners(@RequestParam(required = false) String q) {
        return runnerService.searchRunners(q);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RunnerProfileDto createRunner(@Valid @RequestBody CreateRunnerRequest request) {
        return runnerService.createRunner(request);
    }

    @GetMapping("/{slug}")
    public RunnerProfileDto getRunnerProfile(@PathVariable String slug) {
        return runnerService.getRunnerProfile(slug);
    }

    @PutMapping("/{slug}")
    public RunnerProfileDto updateProfile(
            @PathVariable String slug,
            @Valid @RequestBody UpdateRunnerProfileRequest request
    ) {
        return runnerService.updateProfile(slug, request);
    }

    @PostMapping("/{slug}/prs")
    @ResponseStatus(HttpStatus.CREATED)
    public RunnerProfileDto addPersonalRecord(
            @PathVariable String slug,
            @Valid @RequestBody CreatePersonalRecordRequest request
    ) {
        return runnerService.addPersonalRecord(slug, request);
    }

    @DeleteMapping("/{slug}/prs/{recordId}")
    public RunnerProfileDto deletePersonalRecord(
            @PathVariable String slug,
            @PathVariable UUID recordId
    ) {
        return runnerService.deletePersonalRecord(slug, recordId);
    }

    @PatchMapping("/{slug}/privacy")
    public RunnerProfileDto updatePrivacy(
            @PathVariable String slug,
            @RequestBody PrivacyUpdateRequest request
    ) {
        return runnerService.updatePrivacy(slug, request.hidden());
    }
}
