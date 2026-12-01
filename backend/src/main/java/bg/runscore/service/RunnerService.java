package bg.runscore.service;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.claim.GpxClaimVerifier;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.ClaimRequestDto;
import bg.runscore.dto.ClaimRunnerRequest;
import bg.runscore.dto.CreatePersonalRecordRequest;
import bg.runscore.dto.CreateRunnerRequest;
import bg.runscore.dto.GpxClaimRequest;
import bg.runscore.dto.ManualClaimRequest;
import bg.runscore.dto.PrivacyRemovalRequestDto;
import bg.runscore.dto.PrivacyRemovalRequestPayload;
import bg.runscore.dto.ReviewClaimRequest;
import bg.runscore.dto.ReviewPrivacyRemovalRequest;
import bg.runscore.dto.RunnerDirectoryPageDto;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;
import bg.runscore.dto.RunnerProfileDto;
import bg.runscore.dto.RunnerSummaryDto;
import bg.runscore.dto.UpdateRunnerProfileRequest;
import bg.runscore.repository.RunnerRepository;
import bg.runscore.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class RunnerService {

    private static final Logger log = LoggerFactory.getLogger(RunnerService.class);

    private final RunnerRepository runnerRepository;
    private final UserRepository userRepository;
    private final EmailNotificationService emailNotificationService;
    private final String privacyNotifyEmail;
    private final String adminEmails;

    public RunnerService(
            RunnerRepository runnerRepository,
            UserRepository userRepository,
            EmailNotificationService emailNotificationService,
            @Value("${app.mail.privacy-notify-email:}") String privacyNotifyEmail,
            @Value("${app.auth.admin-emails:}") String adminEmails
    ) {
        this.runnerRepository = runnerRepository;
        this.userRepository = userRepository;
        this.emailNotificationService = emailNotificationService;
        this.privacyNotifyEmail = privacyNotifyEmail;
        this.adminEmails = adminEmails;
    }

    private void requireVerifiedEmail(AuthenticatedUser actor) {
        userRepository.findById(actor.userId()).ifPresent(account -> {
            if (!account.emailVerified()) {
                throw new ForbiddenException(
                        "Please verify your email address first before claiming a runner profile."
                );
            }
        });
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
    public RunnerProfileDto claimRunner(String slug, ClaimRunnerRequest request, AuthenticatedUser actor) {
        requireVerifiedEmail(actor);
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

        String proof = request != null ? request.bibOrFiveKmId() : null;
        if (hasOfficialBibs) {
            if (proof == null || proof.isBlank()) {
                throw new IllegalArgumentException(
                        "Enter your bib number or runner ID from an official race to verify this profile"
                );
            }
            if (!matchesBibOrFiveKmId(proof, history)) {
                throw new ForbiddenException(
                        "Verification failed — that bib number or runner ID does not match any official race on this profile."
                );
            }
        }

        boolean claimed = runnerRepository.claimRunner(runner.getId(), actor.userId());
        if (!claimed) {
            throw new ForbiddenException("This runner profile has already been claimed");
        }
        String summary = hasOfficialBibs ? "Matched official bib/ID: " + proof.trim() : "Claimed profile with no prior official bibs";
        UUID claimId = runnerRepository.insertClaimRequest(
                runner.getId(), actor.userId(), "bib_verify", "approved", summary, null
        );
        runnerRepository.rejectOtherPendingClaimsForRunner(runner.getId(), claimId, null);
        return getRunnerProfile(slug, actor.userId());
    }

    @Transactional
    public RunnerProfileDto claimRunnerWithGpx(String slug, GpxClaimRequest request, AuthenticatedUser actor) {
        requireVerifiedEmail(actor);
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
        GpxClaimVerifier.GpxVerificationResult verification = GpxClaimVerifier.verifyAgainstHistory(
                request.gpxContent(), history
        );
        if (!verification.matched()) {
            throw new ForbiddenException(verification.message());
        }

        boolean claimed = runnerRepository.claimRunner(runner.getId(), actor.userId());
        if (!claimed) {
            throw new ForbiddenException("This runner profile has already been claimed");
        }

        String fileLabel = request.fileName() != null && !request.fileName().isBlank()
                ? request.fileName().trim() + " — "
                : "";
        UUID claimId = runnerRepository.insertClaimRequest(
                runner.getId(),
                actor.userId(),
                "gpx_upload",
                "approved",
                fileLabel + verification.message(),
                null
        );
        runnerRepository.rejectOtherPendingClaimsForRunner(runner.getId(), claimId, null);
        return getRunnerProfile(slug, actor.userId());
    }

    @Transactional
    public RunnerProfileDto submitManualClaimRequest(
            String slug,
            ManualClaimRequest request,
            AuthenticatedUser actor
    ) {
        requireVerifiedEmail(actor);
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
        if (runnerRepository.hasPendingClaimRequest(runner.getId(), actor.userId())) {
            throw new IllegalArgumentException("You already have a pending verification request for this profile");
        }

        runnerRepository.insertClaimRequest(
                runner.getId(),
                actor.userId(),
                "manual_review",
                "pending",
                request.note().trim(),
                null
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

    public List<ClaimRequestDto> listClaimRequests(String status) {
        return runnerRepository.findClaimRequests(status);
    }

    @Transactional
    public ClaimRequestDto reviewClaimRequest(
            UUID claimId,
            ReviewClaimRequest request,
            AuthenticatedUser reviewer
    ) {
        ClaimRequestDto existing = runnerRepository.findClaimRequestById(claimId)
                .orElseThrow(() -> new ResourceNotFoundException("Claim request not found: " + claimId));
        if (!"pending".equalsIgnoreCase(existing.status())) {
            throw new IllegalArgumentException("This claim request has already been reviewed");
        }

        String note = blankToNull(request.reviewerNote());
        if (request.approve()) {
            if (runnerRepository.findByUserId(existing.userId()).isPresent()) {
                throw new IllegalArgumentException("This user account is already linked to another runner profile");
            }
            boolean claimed = runnerRepository.claimRunner(existing.runnerId(), existing.userId());
            if (!claimed) {
                throw new ForbiddenException("This runner profile has already been claimed");
            }
            runnerRepository.updateClaimRequestStatus(claimId, "approved", note, reviewer.userId());
            runnerRepository.rejectOtherPendingClaimsForRunner(existing.runnerId(), claimId, reviewer.userId());
        } else {
            runnerRepository.updateClaimRequestStatus(claimId, "rejected", note, reviewer.userId());
        }

        return runnerRepository.findClaimRequestById(claimId).orElseThrow();
    }

    @Transactional
    public PrivacyRemovalRequestDto submitPrivacyRemovalRequest(String slug, PrivacyRemovalRequestPayload request) {
        Runner runner = findRunnerOrThrow(slug);
        if (runner.isHidden()) {
            throw new IllegalArgumentException("This runner profile is already hidden.");
        }
        String normalizedEmail = request.requesterEmail().trim().toLowerCase(Locale.ROOT);
        if (runnerRepository.hasPendingPrivacyRemovalRequest(runner.getId(), normalizedEmail)) {
            throw new IllegalArgumentException(
                    "A privacy removal request for this profile from this email is already pending."
            );
        }

        UUID requestId = runnerRepository.insertPrivacyRemovalRequest(
                runner.getId(),
                request.requesterName().trim(),
                normalizedEmail,
                blankToNull(request.reason())
        );
        PrivacyRemovalRequestDto saved = runnerRepository.findPrivacyRemovalRequestById(requestId).orElseThrow();
        notifyAdminOfPrivacyRequest(saved);
        return saved;
    }

    private void notifyAdminOfPrivacyRequest(PrivacyRemovalRequestDto saved) {
        String targetEmail = resolvePrivacyNotifyEmail(privacyNotifyEmail, adminEmails);
        if (targetEmail == null || !emailNotificationService.isConfigured()) {
            return;
        }
        try {
            emailNotificationService.sendPrivacyRemovalNotification(targetEmail, saved);
        } catch (Exception ex) {
            log.warn("Failed to send GDPR removal notification email for {}: {}", saved.runnerSlug(), ex.getMessage());
        }
    }

    private static String resolvePrivacyNotifyEmail(String configuredEmail, String adminEmails) {
        if (configuredEmail != null && !configuredEmail.isBlank()) {
            return configuredEmail.trim();
        }
        if (adminEmails != null && !adminEmails.isBlank()) {
            for (String candidate : adminEmails.split("[,;]")) {
                String trimmed = candidate.trim();
                if (!trimmed.isEmpty()) {
                    return trimmed;
                }
            }
        }
        return null;
    }

    public List<PrivacyRemovalRequestDto> listPrivacyRemovalRequests(String status) {
        return runnerRepository.findPrivacyRemovalRequests(status);
    }

    @Transactional
    public PrivacyRemovalRequestDto reviewPrivacyRemovalRequest(
            UUID requestId,
            ReviewPrivacyRemovalRequest request,
            AuthenticatedUser reviewer
    ) {
        PrivacyRemovalRequestDto existing = runnerRepository.findPrivacyRemovalRequestById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Privacy removal request not found: " + requestId));
        if (!"pending".equalsIgnoreCase(existing.status())) {
            throw new IllegalArgumentException("This privacy removal request has already been reviewed");
        }

        String note = blankToNull(request.reviewerNote());
        if (request.approve()) {
            runnerRepository.updatePrivacy(existing.runnerId(), true);
            runnerRepository.updatePrivacyRemovalRequestStatus(requestId, "approved", note, reviewer.userId());
            runnerRepository.approveOtherPendingPrivacyRequestsForRunner(
                    existing.runnerId(), requestId, reviewer.userId()
            );
        } else {
            runnerRepository.updatePrivacyRemovalRequestStatus(requestId, "rejected", note, reviewer.userId());
        }

        return runnerRepository.findPrivacyRemovalRequestById(requestId).orElseThrow();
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
        boolean hasPendingClaim = viewerUserId != null
                && !runner.isClaimed()
                && runnerRepository.hasPendingClaimRequest(runner.getId(), viewerUserId);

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
                null,
                runner.isHidden() ? null : runner.getCity(),
                runner.getDisplayClub(),
                runner.isHidden(),
                runner.isClaimed(),
                0
        );
    }
}
