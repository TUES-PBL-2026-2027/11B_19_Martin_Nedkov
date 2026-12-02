package bg.runscore.service;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.CreatePersonalRecordRequest;
import bg.runscore.dto.CreateRunnerRequest;
import bg.runscore.dto.RunnerDirectoryPageDto;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;
import bg.runscore.dto.RunnerProfileDto;
import bg.runscore.dto.RunnerSummaryDto;
import bg.runscore.dto.UpdateRunnerProfileRequest;
import bg.runscore.repository.ClaimRequestRepository;
import bg.runscore.repository.PersonalRecordRepository;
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
    private final PersonalRecordRepository personalRecordRepository;
    private final ClaimRequestRepository claimRequestRepository;

    public RunnerService(
            RunnerRepository runnerRepository,
            PersonalRecordRepository personalRecordRepository,
            ClaimRequestRepository claimRequestRepository
    ) {
        this.runnerRepository = runnerRepository;
        this.personalRecordRepository = personalRecordRepository;
        this.claimRequestRepository = claimRequestRepository;
    }

    public List<RunnerSummaryDto> searchRunners(String query) {
        String normalized = BulgarianTransliterator.normalizeName(query);
        return runnerRepository.searchRunners(query, normalized).stream()
                .map(this::toSummary)
                .toList();
    }

    public RunnerDirectoryPageDto getDirectory(
            String query,
            String gender,
            String city,
            boolean claimedOnly,
            int page,
            int pageSize
    ) {
        String normalized = BulgarianTransliterator.normalizeName(query);
        return runnerRepository.findDirectoryPage(query, normalized, gender, city, claimedOnly, page, pageSize);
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
    public RunnerProfileDto unlinkResultFromProfile(String slug, UUID resultId, AuthenticatedUser actor) {
        Runner runner = findRunnerOrThrow(slug);
        requireOwner(runner, actor);

        String detachedSlug = BulgarianTransliterator.toSlug(runner.getFullName())
                + "-other-" + UUID.randomUUID().toString().substring(0, 6);
        Runner detached = runnerRepository.createRunner(
                detachedSlug,
                runner.getFullName(),
                runner.getNormalizedName(),
                runner.getGender(),
                null,
                null,
                null,
                null,
                null
        );

        boolean moved = runnerRepository.reassignResultToRunner(resultId, runner.getId(), detached.getId());
        if (!moved) {
            throw new ResourceNotFoundException("Race result not found on this profile: " + resultId);
        }
        return getRunnerProfile(slug, actor.userId());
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
        boolean hasPendingClaim = viewerUserId != null
                && !runner.isClaimed()
                && claimRequestRepository.hasPendingClaimRequest(runner.getId(), viewerUserId);

        List<RunnerPbDto> allPbs = new ArrayList<>();
        if (!runner.isHidden()) {
            allPbs.addAll(personalRecordRepository.findOfficialRacePersonalBests(runner.getId()));
            allPbs.addAll(personalRecordRepository.findCustomPersonalRecords(runner.getId()));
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
                ownedByCurrentUser ? runner.getBirthYear() : null,
                runner.isHidden() ? null : runner.getCity(),
                runner.getDisplayClub(),
                runner.getDisplayBio(),
                runner.isHidden(),
                runner.isClaimed(),
                ownedByCurrentUser,
                hasPendingClaim,
                runner.isStravaConnected(),
                runner.isHidden() ? null : runner.getStravaAthleteId(),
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
        personalRecordRepository.insertPersonalRecord(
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

        boolean deleted = personalRecordRepository.deletePersonalRecord(runner.getId(), recordId);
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

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private RunnerSummaryDto toSummary(Runner runner) {
        return new RunnerSummaryDto(
                runner.getId(),
                runner.getSlug(),
                runner.getDisplayName(),
                runner.getGender().getDbValue(),
                null,
                runner.isHidden() ? null : runner.getCity(),
                runner.getDisplayClub(),
                runner.isHidden(),
                runner.isClaimed(),
                0
        );
    }
}
