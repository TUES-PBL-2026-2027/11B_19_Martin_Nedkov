package bg.runscore.service;

import bg.runscore.domain.model.Runner;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;
import bg.runscore.dto.RunnerProfileDto;
import bg.runscore.dto.RunnerSummaryDto;
import bg.runscore.repository.RunnerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RunnerService {

    private final RunnerRepository runnerRepository;

    public RunnerService(RunnerRepository runnerRepository) {
        this.runnerRepository = runnerRepository;
    }

    public List<RunnerSummaryDto> searchRunners(String query) {
        String normalized = BulgarianTransliterator.normalizeName(query);
        return runnerRepository.searchRunners(query, normalized).stream()
                .map(this::toSummary)
                .toList();
    }

    public RunnerProfileDto getRunnerProfile(String slug) {
        Runner runner = runnerRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + slug));

        List<RunnerPbDto> pbs = runner.isHidden()
                ? List.of()
                : runnerRepository.findPersonalBests(runner.getId());
        List<RunnerHistoryDto> history = runnerRepository.findRaceHistory(runner.getId());

        return new RunnerProfileDto(
                runner.getId(),
                runner.getSlug(),
                runner.getDisplayName(),
                runner.getGender().getDbValue(),
                runner.isHidden() ? null : runner.getBirthYear(),
                runner.isHidden() ? null : runner.getCity(),
                runner.getDisplayClub(),
                runner.isHidden(),
                pbs,
                history
        );
    }

    @Transactional
    public RunnerProfileDto updatePrivacy(String slug, boolean hidden) {
        Runner runner = runnerRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + slug));
        runnerRepository.updatePrivacy(runner.getId(), hidden);
        return getRunnerProfile(slug);
    }

    private RunnerSummaryDto toSummary(Runner runner) {
        return new RunnerSummaryDto(
                runner.getId(),
                runner.getSlug(),
                runner.getDisplayName(),
                runner.getGender().getDbValue(),
                runner.isHidden() ? null : runner.getBirthYear(),
                runner.isHidden() ? null : runner.getCity(),
                runner.getDisplayClub(),
                runner.isHidden()
        );
    }
}
