package bg.runscore.service;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.UserAccount;
import bg.runscore.dto.ManualClaimRequest;
import bg.runscore.dto.PrivacyRemovalRequestDto;
import bg.runscore.dto.PrivacyRemovalRequestPayload;
import bg.runscore.dto.ReviewPrivacyRemovalRequest;
import bg.runscore.repository.ClaimRequestRepository;
import bg.runscore.repository.PrivacyRequestRepository;
import bg.runscore.repository.RunnerRepository;
import bg.runscore.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RunnerClaimAndPrivacyServiceTest {

    @Test
    void manualClaimRejectsUnverifiedEmail() {
        RunnerRepository runnerRepo = mock(RunnerRepository.class);
        ClaimRequestRepository claimRepo = mock(ClaimRequestRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        RunnerService runnerService = mock(RunnerService.class);

        UUID userId = UUID.randomUUID();
        AuthenticatedUser actor = new AuthenticatedUser(userId, "runner@example.com", "Ivan", "runner");
        when(userRepo.findById(userId)).thenReturn(Optional.of(
                new UserAccount(userId, "runner@example.com", "hash", "Ivan", "runner", false, null, OffsetDateTime.now())
        ));

        RunnerClaimService service = new RunnerClaimService(runnerRepo, claimRepo, userRepo, runnerService);

        assertThatThrownBy(() -> service.submitManualClaimRequest(
                "ivan-petrov",
                new ManualClaimRequest("My profile"),
                actor
        ))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("verify your email");
    }

    @Test
    void manualClaimRejectsDuplicatePendingRequest() {
        RunnerRepository runnerRepo = mock(RunnerRepository.class);
        ClaimRequestRepository claimRepo = mock(ClaimRequestRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        RunnerService runnerService = mock(RunnerService.class);

        UUID userId = UUID.randomUUID();
        UUID runnerId = UUID.randomUUID();
        AuthenticatedUser actor = new AuthenticatedUser(userId, "runner@example.com", "Ivan", "runner");
        Runner unclaimed = new Runner(
                runnerId, "ivan-petrov", "Ivan Petrov", "ivan petrov",
                Gender.M, 1995, "Sofia", null, null, false, null, null, null, null
        );

        when(userRepo.findById(userId)).thenReturn(Optional.of(
                new UserAccount(userId, "runner@example.com", "hash", "Ivan", "runner", true, OffsetDateTime.now(), OffsetDateTime.now())
        ));
        when(runnerRepo.findBySlug("ivan-petrov")).thenReturn(Optional.of(unclaimed));
        when(runnerRepo.findByUserId(userId)).thenReturn(Optional.empty());
        when(claimRepo.hasPendingClaimRequest(runnerId, userId)).thenReturn(true);

        RunnerClaimService service = new RunnerClaimService(runnerRepo, claimRepo, userRepo, runnerService);

        assertThatThrownBy(() -> service.submitManualClaimRequest(
                "ivan-petrov",
                new ManualClaimRequest("Please verify"),
                actor
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already have a pending verification request");
    }

    @Test
    void submitPrivacyRequestRejectsAlreadyHiddenProfile() {
        RunnerRepository runnerRepo = mock(RunnerRepository.class);
        PrivacyRequestRepository privacyRepo = mock(PrivacyRequestRepository.class);
        EmailNotificationService emailService = mock(EmailNotificationService.class);

        Runner hidden = new Runner(
                UUID.randomUUID(), "ivan-petrov", "Ivan Petrov", "ivan petrov",
                Gender.M, 1995, "Sofia", null, null, true, null, null, null, null
        );
        when(runnerRepo.findBySlug("ivan-petrov")).thenReturn(Optional.of(hidden));

        PrivacyRequestService service = new PrivacyRequestService(
                runnerRepo, privacyRepo, emailService, "", ""
        );

        assertThatThrownBy(() -> service.submitPrivacyRemovalRequest(
                "ivan-petrov",
                new PrivacyRemovalRequestPayload("Ivan Petrov", "ivan@example.com", "GDPR")
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already hidden");
    }

    @Test
    void approvingPrivacyRemovalRequestHidesRunnerAndUpdatesStatus() {
        RunnerRepository runnerRepo = mock(RunnerRepository.class);
        PrivacyRequestRepository privacyRepo = mock(PrivacyRequestRepository.class);
        EmailNotificationService emailService = mock(EmailNotificationService.class);

        UUID requestId = UUID.randomUUID();
        UUID runnerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        AuthenticatedUser admin = new AuthenticatedUser(adminId, "admin@runscore.bg", "Admin", "admin");

        PrivacyRemovalRequestDto pending = new PrivacyRemovalRequestDto(
                requestId, runnerId, "ivan-petrov", "Ivan Petrov",
                "Ivan Petrov", "ivan@example.com", "GDPR", "pending", null, OffsetDateTime.now(), null
        );
        PrivacyRemovalRequestDto approved = new PrivacyRemovalRequestDto(
                requestId, runnerId, "ivan-petrov", "Ivan Petrov",
                "Ivan Petrov", "ivan@example.com", "GDPR", "approved", "Hidden", OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(privacyRepo.findPrivacyRemovalRequestById(requestId)).thenReturn(Optional.of(pending), Optional.of(approved));

        PrivacyRequestService service = new PrivacyRequestService(
                runnerRepo, privacyRepo, emailService, "", ""
        );
        PrivacyRemovalRequestDto result = service.reviewPrivacyRemovalRequest(
                requestId,
                new ReviewPrivacyRemovalRequest(true, "Hidden"),
                admin
        );

        assertThat(result.status()).isEqualTo("approved");
        verify(runnerRepo).updatePrivacy(runnerId, true);
        verify(privacyRepo).updatePrivacyRemovalRequestStatus(requestId, "approved", "Hidden", adminId);
        verify(privacyRepo).approveOtherPendingPrivacyRequestsForRunner(runnerId, requestId, adminId);
    }

    @Test
    void reviewingNonPendingPrivacyRequestThrows() {
        RunnerRepository runnerRepo = mock(RunnerRepository.class);
        PrivacyRequestRepository privacyRepo = mock(PrivacyRequestRepository.class);
        EmailNotificationService emailService = mock(EmailNotificationService.class);

        UUID requestId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        AuthenticatedUser admin = new AuthenticatedUser(adminId, "admin@runscore.bg", "Admin", "admin");
        PrivacyRemovalRequestDto alreadyReviewed = new PrivacyRemovalRequestDto(
                requestId, UUID.randomUUID(), "ivan-petrov", "Ivan Petrov",
                "Ivan Petrov", "ivan@example.com", "GDPR", "approved", "Done", OffsetDateTime.now(), OffsetDateTime.now()
        );
        when(privacyRepo.findPrivacyRemovalRequestById(requestId)).thenReturn(Optional.of(alreadyReviewed));

        PrivacyRequestService service = new PrivacyRequestService(
                runnerRepo, privacyRepo, emailService, "", ""
        );

        assertThatThrownBy(() -> service.reviewPrivacyRemovalRequest(
                requestId,
                new ReviewPrivacyRemovalRequest(false, "Late"),
                admin
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already been reviewed");
    }
}
