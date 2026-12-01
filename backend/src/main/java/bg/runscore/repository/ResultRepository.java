package bg.runscore.repository;

import bg.runscore.domain.model.ResultStatus;
import bg.runscore.dto.LeaderboardEntryDto;
import bg.runscore.dto.LiveStandingDto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface ResultRepository {

    List<LeaderboardEntryDto> findLeaderboard(String raceSlug, UUID distanceId, String gender, String searchQuery);

    List<LiveStandingDto> findLiveStandings(String raceSlug, UUID distanceId);

    default void upsertResult(
            UUID raceDistanceId,
            UUID runnerId,
            String bibNumber,
            ResultStatus status,
            Long finishTimeMs,
            String category
    ) {
        upsertResult(raceDistanceId, runnerId, bibNumber, status, finishTimeMs, category, null, null);
    }

    void upsertResult(
            UUID raceDistanceId,
            UUID runnerId,
            String bibNumber,
            ResultStatus status,
            Long finishTimeMs,
            String category,
            BigDecimal distanceAchievedKm,
            Integer lapsCompleted
    );

    Optional<UUID> findResultIdByDistanceAndBib(UUID raceDistanceId, String bibNumber);

    void upsertSplitEvent(UUID resultId, UUID checkpointId, OffsetDateTime recordedAt, long elapsedMs);

    boolean isLastCheckpoint(UUID raceDistanceId, UUID checkpointId);

    void markResultStatusAndFinishTime(UUID resultId, ResultStatus status, Long finishTimeMs);

    int countResultsByDistance(UUID raceDistanceId);

    int deleteResultsNotInRunnerSet(UUID raceDistanceId, Set<UUID> validRunnerIds);
}
