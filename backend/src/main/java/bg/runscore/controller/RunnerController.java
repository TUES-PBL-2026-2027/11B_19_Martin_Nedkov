package bg.runscore.controller;

import bg.runscore.dto.PrivacyUpdateRequest;
import bg.runscore.dto.RunnerProfileDto;
import bg.runscore.dto.RunnerSummaryDto;
import bg.runscore.service.RunnerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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

    @GetMapping("/{slug}")
    public RunnerProfileDto getRunnerProfile(@PathVariable String slug) {
        return runnerService.getRunnerProfile(slug);
    }

    @PatchMapping("/{slug}/privacy")
    public RunnerProfileDto updatePrivacy(
            @PathVariable String slug,
            @RequestBody PrivacyUpdateRequest request
    ) {
        return runnerService.updatePrivacy(slug, request.hidden());
    }
}
