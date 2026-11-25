package bg.runscore.service;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.domain.ranking.PerformanceIndexCalculator;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.ClaimRunnerRequest;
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
    public RunnerProfileDto createRunner(CreateRunnerRequest request, AuthenticatedUser actor) {
        if (runnerRepository.findByUserId(actor.userId()).isPresent()) {
            throw new IllegalArgumentException("Your account is already linked to a runner profile");
        }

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
                blankToNull(request.bio()),
                actor.userId()
        );
        return getRunnerProfile(slug, actor.userId());
    }

    @Transactional
    public RunnerProfileDto claimRunner(String slug, ClaimRunnerRequest request, AuthenticatedUser actor) {
        Runner runner = findRunnerOrThrow(slug);

        if (runner.isOwnedBy(actor.userId())) {
            return getRunnerProfile(slug, actor.userId());
        }
        if (runner.isClaimed()) {
            throw new ForbiddenException("This runner profile has already been claimed");
        }
        if (runnerRepository.findByUserId(actor.userId()).isPresent()) {
            throw new IllegalArgumentException("Your account is already linked to a runner profile");
        }

        List<RunnerHistoryDto> history = runnerRepository.findRaceHistory(runner.getId());
        boolean hasOfficialBibs = history.stream()
                .anyMatch(h -> h.bibNumber() != null && !h.bibNumber().isBlank());

        if (hasOfficialBibs) {
            String proof = request != null ? request.bibOrFiveKmId() : null;
            if (proof == null || proof.isBlank()) {
                throw new IllegalArgumentException(
                        "Enter your bib number or 5kmrun ID from an official race to verify this profile"
                );
            }
            if (!matchesBibOrFiveKmId(proof, history)) {
                throw new ForbiddenException(
                        "Verification failed — that bib number or 5kmrun ID does not match any official race on this profile."
                );
            }
        }

        boolean claimed = runnerRepository.claimRunner(runner.getId(), actor.userId());
        if (!claimed) {
            throw new ForbiddenException("This runner profile has already been claimed");
        }
        return getRunnerProfile(slug, actor.userId());
    }

    public static boolean matchesBibOrFiveKmId(String rawInput, List<RunnerHistoryDto> history) {
        if (rawInput == null || rawInput.isBlank() || history == null || history.isEmpty()) {
            return false;
        }
        String normalizedInput = normalizeBib(rawInput);
        if (normalizedInput.isEmpty()) {
            return false;
        }
        for (RunnerHistoryDto item : history) {
            if (item == null || item.bibNumber() == null || item.bibNumber().isBlank()) {
                continue;
            }
            if (normalizedInput.equals(normalizeBib(item.bibNumber()))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeBib(String value) {
        return value.trim().replaceFirst("^#+", "").trim().toLowerCase();
    }

    @Transactional
    public RunnerProfileDto updateProfile(
            String slug,
            UpdateRunnerProfileRequest request,
            AuthenticatedUser actor
    ) {
        Runner runner = findRunnerOrThrow(slug);
        requireOwner(runner, actor);

        runnerRepository.updateProfile(
                runner.getId(),
                request.birthYear(),
                blankToNull(request.city()),
                blankToNull(request.club()),
                blankToNull(request.bio())
        );
        return getRunnerProfile(slug, actor.userId());
    }

    public RunnerProfileDto getRunnerProfile(String slug, UUID viewerUserId) {
        Runner runner = findRunnerOrThrow(slug);
        boolean ownedByCurrentUser = runner.isOwnedBy(viewerUserId);

        List<RunnerPbDto> allPbs = new ArrayList<>();
        if (!runner.isHidden()) {
            allPbs.addAll(runnerRepository.findOfficialRacePersonalBests(runner.getId()));
            allPbs.addAll(runnerRepository.findCustomPersonalRecords(runner.getId()));
            allPbs.sort(Comparator
                    .comparing(RunnerPbDto::distanceKm)
                    .thenComparingLong(RunnerPbDto::pbTimeMs));
        }

        List<RunnerHistoryDto> history = runnerRepository.findRaceHistory(runner.getId());

        Double bestPct = null;
        if (!runner.isHidden()) {
            for (RunnerHistoryDto item : history) {
                if (!"finished".equalsIgnoreCase(item.status())
                        || item.finishTimeFormatted() == null
                        || item.distanceKm() == null) {
                    continue;
                }
                try {
                    long ms = RaceTime.parse(item.finishTimeFormatted()).toMillis();
                    double pct = PerformanceIndexCalculator.computePerformancePct(
                            runner.getGender(),
                            item.distanceKm().doubleValue(),
                            0,
                            ms
                    );
                    if (bestPct == null || pct > bestPct) {
                        bestPct = pct;
                    }
                } catch (IllegalArgumentException ignored) {
                    // skip unparseable time
                }
            }
        }
        Integer indexPoints = bestPct != null ? PerformanceIndexCalculator.toIndexPoints(bestPct) : null;
        String tier = bestPct != null ? PerformanceIndexCalculator.tierLabel(bestPct) : null;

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
                runner.isClaimed(),
                ownedByCurrentUser,
                runner.isStravaConnected(),
                runner.isHidden() ? null : runner.getStravaAthleteId(),
                bestPct,
                indexPoints,
                tier,
                allPbs,
                history
        );
    }

    @Transactional
    public RunnerProfileDto addPersonalRecord(
            String slug,
            CreatePersonalRecordRequest request,
            AuthenticatedUser actor
    ) {
        Runner runner = findRunnerOrThrow(slug);
        requireOwner(runner, actor);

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
        return getRunnerProfile(slug, actor.userId());
    }

    @Transactional
    public RunnerProfileDto deletePersonalRecord(String slug, UUID recordId, AuthenticatedUser actor) {
        Runner runner = findRunnerOrThrow(slug);
        requireOwner(runner, actor);

        boolean deleted = runnerRepository.deletePersonalRecord(runner.getId(), recordId);
        if (!deleted) {
            throw new ResourceNotFoundException("Personal record not found: " + recordId);
        }
        return getRunnerProfile(slug, actor.userId());
    }

    @Transactional
    public RunnerProfileDto updatePrivacy(String slug, boolean hidden, AuthenticatedUser actor) {
        Runner runner = findRunnerOrThrow(slug);
        requireOwner(runner, actor);

        runnerRepository.updatePrivacy(runner.getId(), hidden);
        return getRunnerProfile(slug, actor.userId());
    }

    private void requireOwner(Runner runner, AuthenticatedUser actor) {
        if (!runner.isOwnedBy(actor.userId())) {
            throw new ForbiddenException("Only the profile owner can modify this profile");
        }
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
