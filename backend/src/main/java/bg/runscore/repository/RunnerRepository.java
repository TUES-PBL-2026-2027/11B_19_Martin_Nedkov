package bg.runscore.repository;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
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

    Optional<Runner> findBySlug(String slug);

    Optional<Runner> findByUserId(UUID userId);

    Optional<Runner> findByNormalizedNameAndBirthYear(String normalizedName, Integer birthYear);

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

    void updateProfile(UUID runnerId, Integer birthYear, String city, String club, String bio);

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

    List<FinishedResultRow> findFinishedResultsLastYears(int years);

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

    record FinishedResultRow(
            UUID runnerId,
            String runnerSlug,
            String runnerName,
            String gender,
            String club,
            String city,
            String raceSlug,
            String raceName,
            OffsetDateTime startDate,
            String surface,
            String distanceLabel,
            BigDecimal distanceKm,
            int elevationGainM,
            long finishTimeMs,
            String finishTimeFormatted,
            String pacePerKm
    ) {
    }
}
