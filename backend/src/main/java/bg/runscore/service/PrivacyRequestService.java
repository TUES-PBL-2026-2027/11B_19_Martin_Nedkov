package bg.runscore.service;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.model.Runner;
import bg.runscore.dto.PrivacyRemovalRequestDto;
import bg.runscore.dto.PrivacyRemovalRequestPayload;
import bg.runscore.dto.ReviewPrivacyRemovalRequest;
import bg.runscore.repository.PrivacyRequestRepository;
import bg.runscore.repository.RunnerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class PrivacyRequestService {

    private static final Logger log = LoggerFactory.getLogger(PrivacyRequestService.class);

    private final RunnerRepository runnerRepository;
    private final PrivacyRequestRepository privacyRequestRepository;
    private final EmailNotificationService emailNotificationService;
    private final String privacyNotifyEmail;
    private final String adminEmails;

    public PrivacyRequestService(
            RunnerRepository runnerRepository,
            PrivacyRequestRepository privacyRequestRepository,
            EmailNotificationService emailNotificationService,
            @Value("${app.mail.privacy-notify-email:}") String privacyNotifyEmail,
            @Value("${app.auth.admin-emails:}") String adminEmails
    ) {
        this.runnerRepository = runnerRepository;
        this.privacyRequestRepository = privacyRequestRepository;
        this.emailNotificationService = emailNotificationService;
        this.privacyNotifyEmail = privacyNotifyEmail;
        this.adminEmails = adminEmails;
    }

    @Transactional
    public PrivacyRemovalRequestDto submitPrivacyRemovalRequest(String slug, PrivacyRemovalRequestPayload request) {
        Runner runner = runnerRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + slug));
        if (runner.isHidden()) {
            throw new IllegalArgumentException("This runner profile is already hidden.");
        }
        String normalizedEmail = request.requesterEmail().trim().toLowerCase(Locale.ROOT);
        if (privacyRequestRepository.hasPendingPrivacyRemovalRequest(runner.getId(), normalizedEmail)) {
            throw new IllegalArgumentException(
                    "A privacy removal request for this profile from this email is already pending."
            );
        }

        UUID requestId = privacyRequestRepository.insertPrivacyRemovalRequest(
                runner.getId(),
                request.requesterName().trim(),
                normalizedEmail,
                blankToNull(request.reason())
        );
        PrivacyRemovalRequestDto saved = privacyRequestRepository.findPrivacyRemovalRequestById(requestId).orElseThrow();
        notifyAdminOfPrivacyRequest(saved);
        return saved;
    }

    public List<PrivacyRemovalRequestDto> listPrivacyRemovalRequests(String status) {
        return privacyRequestRepository.findPrivacyRemovalRequests(status);
    }

    @Transactional
    public PrivacyRemovalRequestDto reviewPrivacyRemovalRequest(
            UUID requestId,
            ReviewPrivacyRemovalRequest request,
            AuthenticatedUser reviewer
    ) {
        PrivacyRemovalRequestDto existing = privacyRequestRepository.findPrivacyRemovalRequestById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Privacy removal request not found: " + requestId));
        if (!"pending".equalsIgnoreCase(existing.status())) {
            throw new IllegalArgumentException("This privacy removal request has already been reviewed");
        }

        String note = blankToNull(request.reviewerNote());
        if (request.approve()) {
            runnerRepository.updatePrivacy(existing.runnerId(), true);
            privacyRequestRepository.updatePrivacyRemovalRequestStatus(requestId, "approved", note, reviewer.userId());
            privacyRequestRepository.approveOtherPendingPrivacyRequestsForRunner(
                    existing.runnerId(), requestId, reviewer.userId()
            );
        } else {
            privacyRequestRepository.updatePrivacyRemovalRequestStatus(requestId, "rejected", note, reviewer.userId());
        }

        return privacyRequestRepository.findPrivacyRemovalRequestById(requestId).orElseThrow();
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

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
