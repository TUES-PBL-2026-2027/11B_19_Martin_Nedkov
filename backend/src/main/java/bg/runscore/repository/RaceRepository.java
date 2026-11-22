package bg.runscore.repository;

import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.dto.CreateRaceRequest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RaceRepository {

    List<Race> findRaces(RaceStatus status, RaceSurface surface, String searchQuery);

    Optional<Race> findBySlug(String slug);

    List<Checkpoint> findCheckpointsByRaceId(UUID raceId);

    Optional<RaceDistance> findDistanceById(UUID distanceId);

    Optional<Checkpoint> findCheckpointById(UUID checkpointId);

    Race createRace(String slug, CreateRaceRequest request);
}
