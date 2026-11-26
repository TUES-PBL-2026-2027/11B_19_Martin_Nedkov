package bg.runscore.repository;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.dto.CourseRecordDto;
import bg.runscore.dto.CreateRaceRequest;
import bg.runscore.dto.RaceEditionDto;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface RaceRepository {

    List<Race> findRaces(RaceStatus status, RaceSurface surface, String searchQuery);

    Optional<Race> findBySlug(String slug);

    List<Checkpoint> findCheckpointsByRaceId(UUID raceId);

    List<RaceEditionDto> findEditionsBySeriesId(UUID seriesId);

    List<CourseRecordDto> findCourseRecordsBySeriesId(UUID seriesId);

    Optional<RaceDistance> findDistanceById(UUID distanceId);

    boolean hasFinishedResults(UUID raceDistanceId);

    Optional<Checkpoint> findCheckpointById(UUID checkpointId);

    Race createRace(String slug, CreateRaceRequest request);

    /**
     * Idempotently upserts a discovered race and its distances.
     * Returns a map of distance label -> persisted race_distance_id.
     */
    Map<String, UUID> upsertDiscoveredRace(DiscoveredRace discovered);

    /**
     * Reconciles canonical race_series rows across existing races using RaceSeriesNormalizer
     * so Cyrillic and Latin race editions share a unified series cleanly.
     */
    void reconcileRaceSeries();
}
