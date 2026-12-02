package bg.runscore.repository;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.dto.ClaimRequestDto;
import bg.runscore.dto.PrivacyRemovalRequestDto;
import bg.runscore.dto.RunnerDirectoryPageDto;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RunnerRepository {

    List<Runner> searchRunners(String query, String normalizedQuery);

    RunnerDirectoryPageDto findDirectoryPage(
            String query,
            String normalizedQuery,
            String gender,
            String city,
            boolean claimedOnly,
            int page,
            int pageSize
    );

    Optional<Runner> findBySlug(String slug);

    Optional<Runner> findByUserId(UUID userId);

    Optional<Runner> findByNormalizedNameAndBirthYear(String normalizedName, Integer birthYear);

    Optional<Runner> findBestMatch(String normalizedName, Gender gender, Integer birthYear);

    Runner createRunner(
            String slug,
            String fullName,
            String normalizedName,
            Gender gender,
            Integer birthYear,
            String city,
            String club,
            String bio,
            UUID userId
    );

    default Runner createRunner(
            String slug,
            String fullName,
            String normalizedName,
            Gender gender,
            Integer birthYear,
            String city,
            String club,
            String bio
    ) {
        return createRunner(slug, fullName, normalizedName, gender, birthYear, city, club, bio, null);
    }

    default Runner createRunner(
            String slug,
            String fullName,
            String normalizedName,
            Gender gender,
            Integer birthYear,
            String club
    ) {
        return createRunner(slug, fullName, normalizedName, gender, birthYear, null, club, null, null);
    }

    boolean claimRunner(UUID runnerId, UUID userId);

    boolean reassignResultToRunner(UUID resultId, UUID fromRunnerId, UUID toRunnerId);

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

    boolean hasPendingPrivacyRemovalRequest(UUID runnerId, String requesterEmail);

    UUID insertPrivacyRemovalRequest(UUID runnerId, String requesterName, String requesterEmail, String reason);

    List<PrivacyRemovalRequestDto> findPrivacyRemovalRequests(String status);

    Optional<PrivacyRemovalRequestDto> findPrivacyRemovalRequestById(UUID requestId);

    boolean updatePrivacyRemovalRequestStatus(UUID requestId, String status, String reviewerNote, UUID reviewedBy);

    void approveOtherPendingPrivacyRequestsForRunner(UUID runnerId, UUID excludedRequestId, UUID reviewedBy);

    void updateProfile(UUID runnerId, Integer birthYear, String city, String club, String bio);

    default void updateNationalityIfMissing(UUID runnerId, String nationality) {
    }

    default void overrideNationality(UUID runnerId, String nationality) {
    }

    void updatePrivacy(UUID runnerId, boolean hidden);

    List<RunnerPbDto> findOfficialRacePersonalBests(UUID runnerId);

    List<RunnerPbDto> findCustomPersonalRecords(UUID runnerId);

    RunnerPbDto insertPersonalRecord(
            UUID runnerId,
            String distanceLabel,
            BigDecimal distanceKm,
            long timeMs,
            LocalDate achievedDate,
            String eventName,
            VerificationSource source,
            String proofUrl,
            String externalActivityId
    );

    boolean deletePersonalRecord(UUID runnerId, UUID recordId);

    List<RunnerHistoryDto> findRaceHistory(UUID runnerId);

    void saveStravaTokens(
            UUID runnerId,
            long stravaAthleteId,
            String accessToken,
            String refreshToken,
            OffsetDateTime expiresAt
    );

    Optional<StravaTokenRecord> findStravaTokens(UUID runnerId);

    record StravaTokenRecord(
            long stravaAthleteId,
            String accessToken,
            String refreshToken,
            OffsetDateTime expiresAt
    ) {
    }
}
