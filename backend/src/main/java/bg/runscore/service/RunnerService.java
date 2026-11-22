package bg.runscore.service;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.CreatePersonalRecordRequest;
import bg.runscore.dto.CreateRunnerRequest;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;
import bg.runscore.dto.RunnerProfileDto;
import bg.runscore.dto.RunnerSummaryDto;
import bg.runscore.dto.UpdateRunnerProfileRequest;
import bg.runscore.repository.RunnerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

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

    @Transactional
    public RunnerProfileDto createRunner(CreateRunnerRequest request) {
        String fullName = request.fullName().trim();
        String normalized = BulgarianTransliterator.normalizeName(fullName);
        Gender gender = Gender.fromDbValue(request.gender());

        String baseSlug = BulgarianTransliterator.toSlug(fullName);
        if (request.birthYear() != null) {
            baseSlug = baseSlug + "-" + request.birthYear();
        }
        String slug = runnerRepository.findBySlug(baseSlug).isEmpty()
                ? baseSlug
                : baseSlug + "-" + UUID.randomUUID().toString().substring(0, 6);

        runnerRepository.createRunner(
                slug,
                fullName,
                normalized,
                gender,
                request.birthYear(),
                blankToNull(request.city()),
                blankToNull(request.club()),
                blankToNull(request.bio())
        );
        return getRunnerProfile(slug);
    }

    @Transactional
    public RunnerProfileDto updateProfile(String slug, UpdateRunnerProfileRequest request) {
        Runner runner = findRunnerOrThrow(slug);
        runnerRepository.updateProfile(
                runner.getId(),
                request.birthYear(),
                blankToNull(request.city()),
                blankToNull(request.club()),
                blankToNull(request.bio())
        );
        return getRunnerProfile(slug);
    }

    public RunnerProfileDto getRunnerProfile(String slug) {
        Runner runner = findRunnerOrThrow(slug);

        List<RunnerPbDto> allPbs = new ArrayList<>();
        if (!runner.isHidden()) {
            allPbs.addAll(runnerRepository.findOfficialRacePersonalBests(runner.getId()));
            allPbs.addAll(runnerRepository.findCustomPersonalRecords(runner.getId()));
            allPbs.sort(Comparator
                    .comparing(RunnerPbDto::distanceKm)
                    .thenComparingLong(RunnerPbDto::pbTimeMs));
        }

        List<RunnerHistoryDto> history = runnerRepository.findRaceHistory(runner.getId());

        return new RunnerProfileDto(
                runner.getId(),
                runner.getSlug(),
                runner.getDisplayName(),
                runner.getGender().getDbValue(),
                runner.isHidden() ? null : runner.getBirthYear(),
                runner.isHidden() ? null : runner.getCity(),
                runner.getDisplayClub(),
                runner.getDisplayBio(),
                runner.isHidden(),
                runner.isStravaConnected(),
                runner.isHidden() ? null : runner.getStravaAthleteId(),
                allPbs,
                history
        );
    }

    @Transactional
    public RunnerProfileDto addPersonalRecord(String slug, CreatePersonalRecordRequest request) {
        Runner runner = findRunnerOrThrow(slug);
        RaceTime parsedTime = RaceTime.parse(request.time());

        // Manual entries are ALWAYS stored as SELF_REPORTED — official & Strava badges cannot be spoofed
        runnerRepository.insertPersonalRecord(
                runner.getId(),
                request.distanceLabel().trim(),
                request.distanceKm(),
                parsedTime.toMillis(),
                request.achievedDate(),
                blankToNull(request.eventName()),
                VerificationSource.SELF_REPORTED,
                blankToNull(request.proofUrl()),
                null
        );
        return getRunnerProfile(slug);
    }

    @Transactional
    public RunnerProfileDto deletePersonalRecord(String slug, UUID recordId) {
        Runner runner = findRunnerOrThrow(slug);
        boolean deleted = runnerRepository.deletePersonalRecord(runner.getId(), recordId);
        if (!deleted) {
            throw new ResourceNotFoundException("Personal record not found: " + recordId);
        }
        return getRunnerProfile(slug);
    }

    @Transactional
    public RunnerProfileDto updatePrivacy(String slug, boolean hidden) {
        Runner runner = findRunnerOrThrow(slug);
        runnerRepository.updatePrivacy(runner.getId(), hidden);
        return getRunnerProfile(slug);
    }

    private Runner findRunnerOrThrow(String slug) {
        return runnerRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + slug));
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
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
