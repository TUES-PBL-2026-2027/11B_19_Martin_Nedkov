package bg.runscore.repository;

import bg.runscore.dto.PrivacyRemovalRequestDto;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PrivacyRequestRepository {

    boolean hasPendingPrivacyRemovalRequest(UUID runnerId, String requesterEmail);

    UUID insertPrivacyRemovalRequest(UUID runnerId, String requesterName, String requesterEmail, String reason);

    List<PrivacyRemovalRequestDto> findPrivacyRemovalRequests(String status);

    Optional<PrivacyRemovalRequestDto> findPrivacyRemovalRequestById(UUID requestId);

    boolean updatePrivacyRemovalRequestStatus(UUID requestId, String status, String reviewerNote, UUID reviewedBy);

    void approveOtherPendingPrivacyRequestsForRunner(UUID runnerId, UUID excludedRequestId, UUID reviewedBy);
}
