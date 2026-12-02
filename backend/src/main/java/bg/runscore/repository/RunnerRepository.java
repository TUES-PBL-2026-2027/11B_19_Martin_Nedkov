package bg.runscore.repository;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.Runner;
import bg.runscore.dto.RunnerDirectoryPageDto;
import bg.runscore.dto.RunnerHistoryDto;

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

    void updateProfile(UUID runnerId, Integer birthYear, String city, String club, String bio);

    default void updateNationalityIfMissing(UUID runnerId, String nationality) {
    }

    default void overrideNationality(UUID runnerId, String nationality) {
    }

    void updatePrivacy(UUID runnerId, boolean hidden);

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
