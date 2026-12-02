package bg.runscore.repository;

import bg.runscore.dto.ClaimRequestDto;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClaimRequestRepository {

    UUID insertClaimRequest(
            UUID runnerId,
            UUID userId,
            String method,
            String status,
            String proofSummary,
            UUID reviewedBy
    );

    boolean hasPendingClaimRequest(UUID runnerId, UUID userId);

    List<ClaimRequestDto> findClaimRequests(String status);

    Optional<ClaimRequestDto> findClaimRequestById(UUID claimId);

    boolean updateClaimRequestStatus(UUID claimId, String status, String reviewerNote, UUID reviewedBy);

    void rejectOtherPendingClaimsForRunner(UUID runnerId, UUID approvedClaimId, UUID reviewedBy);
}
