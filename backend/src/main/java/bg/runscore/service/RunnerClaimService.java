package bg.runscore.service;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.claim.GpxClaimVerifier;
import bg.runscore.domain.model.Runner;
import bg.runscore.dto.ClaimRequestDto;
import bg.runscore.dto.ClaimRunnerRequest;
import bg.runscore.dto.GpxClaimRequest;
import bg.runscore.dto.ManualClaimRequest;
import bg.runscore.dto.ReviewClaimRequest;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerProfileDto;
import bg.runscore.repository.ClaimRequestRepository;
import bg.runscore.repository.RunnerRepository;
import bg.runscore.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class RunnerClaimService {

    private final RunnerRepository runnerRepository;
    private final ClaimRequestRepository claimRequestRepository;
    private final UserRepository userRepository;
    private final RunnerService runnerService;

    public RunnerClaimService(
            RunnerRepository runnerRepository,
            ClaimRequestRepository claimRequestRepository,
            UserRepository userRepository,
            RunnerService runnerService
    ) {
        this.runnerRepository = runnerRepository;
        this.claimRequestRepository = claimRequestRepository;
        this.userRepository = userRepository;
        this.runnerService = runnerService;
    }

    @Transactional
    public RunnerProfileDto claimRunner(String slug, ClaimRunnerRequest request, AuthenticatedUser actor) {
        requireVerifiedEmail(actor);
        Runner runner = findRunnerOrThrow(slug);
        if (runner.isOwnedBy(actor.userId())) {
            return runnerService.getRunnerProfile(slug, actor.userId());
        }
        ensureClaimableBy(runner, actor);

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

        claimOrThrow(runner.getId(), actor.userId());
        String summary = hasOfficialBibs
                ? "Matched official bib/ID: " + proof.trim()
                : "Claimed profile with no prior official bibs";
        UUID claimId = claimRequestRepository.insertClaimRequest(
                runner.getId(), actor.userId(), "bib_verify", "approved", summary, null
        );
        claimRequestRepository.rejectOtherPendingClaimsForRunner(runner.getId(), claimId, null);
        return runnerService.getRunnerProfile(slug, actor.userId());
    }

    @Transactional
    public RunnerProfileDto claimRunnerWithGpx(String slug, GpxClaimRequest request, AuthenticatedUser actor) {
        requireVerifiedEmail(actor);
        Runner runner = findRunnerOrThrow(slug);
        if (runner.isOwnedBy(actor.userId())) {
            return runnerService.getRunnerProfile(slug, actor.userId());
        }
        ensureClaimableBy(runner, actor);

        List<RunnerHistoryDto> history = runnerRepository.findRaceHistory(runner.getId());
        GpxClaimVerifier.GpxVerificationResult verification = GpxClaimVerifier.verifyAgainstHistory(
                request.gpxContent(), history
        );
        if (!verification.matched()) {
            throw new ForbiddenException(verification.message());
        }

        claimOrThrow(runner.getId(), actor.userId());
        String fileLabel = request.fileName() != null && !request.fileName().isBlank()
                ? request.fileName().trim() + " — "
                : "";
        UUID claimId = claimRequestRepository.insertClaimRequest(
                runner.getId(),
                actor.userId(),
                "gpx_upload",
                "approved",
                fileLabel + verification.message(),
                null
        );
        claimRequestRepository.rejectOtherPendingClaimsForRunner(runner.getId(), claimId, null);
        return runnerService.getRunnerProfile(slug, actor.userId());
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
            return runnerService.getRunnerProfile(slug, actor.userId());
        }
        ensureClaimableBy(runner, actor);

        if (claimRequestRepository.hasPendingClaimRequest(runner.getId(), actor.userId())) {
            throw new IllegalArgumentException("You already have a pending verification request for this profile");
        }

        claimRequestRepository.insertClaimRequest(
                runner.getId(),
                actor.userId(),
                "manual_review",
                "pending",
                request.note().trim(),
                null
        );
        return runnerService.getRunnerProfile(slug, actor.userId());
    }

    public List<ClaimRequestDto> listClaimRequests(String status) {
        return claimRequestRepository.findClaimRequests(status);
    }

    @Transactional
    public ClaimRequestDto reviewClaimRequest(
            UUID claimId,
            ReviewClaimRequest request,
            AuthenticatedUser reviewer
    ) {
        ClaimRequestDto existing = claimRequestRepository.findClaimRequestById(claimId)
                .orElseThrow(() -> new ResourceNotFoundException("Claim request not found: " + claimId));
        if (!"pending".equalsIgnoreCase(existing.status())) {
            throw new IllegalArgumentException("This claim request has already been reviewed");
        }

        String note = blankToNull(request.reviewerNote());
        if (request.approve()) {
            if (runnerRepository.findByUserId(existing.userId()).isPresent()) {
                throw new IllegalArgumentException("This user account is already linked to another runner profile");
            }
            claimOrThrow(existing.runnerId(), existing.userId());
            claimRequestRepository.updateClaimRequestStatus(claimId, "approved", note, reviewer.userId());
            claimRequestRepository.rejectOtherPendingClaimsForRunner(existing.runnerId(), claimId, reviewer.userId());
        } else {
            claimRequestRepository.updateClaimRequestStatus(claimId, "rejected", note, reviewer.userId());
        }

        return claimRequestRepository.findClaimRequestById(claimId).orElseThrow();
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

    private void requireVerifiedEmail(AuthenticatedUser actor) {
        userRepository.findById(actor.userId()).ifPresent(account -> {
            if (!account.emailVerified()) {
                throw new ForbiddenException(
                        "Please verify your email address first before claiming a runner profile."
                );
            }
        });
    }

    private void ensureClaimableBy(Runner runner, AuthenticatedUser actor) {
        if (runner.isClaimed()) {
            throw new ForbiddenException("This runner profile has already been claimed");
        }
        if (runnerRepository.findByUserId(actor.userId()).isPresent()) {
            throw new IllegalArgumentException("Your account is already linked to a runner profile");
        }
    }

    private void claimOrThrow(UUID runnerId, UUID userId) {
        if (!runnerRepository.claimRunner(runnerId, userId)) {
            throw new ForbiddenException("This runner profile has already been claimed");
        }
    }

    private Runner findRunnerOrThrow(String slug) {
        return runnerRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + slug));
    }

    private static String normalizeBib(String value) {
        return value.trim().replaceFirst("^#+", "").trim().toLowerCase();
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
