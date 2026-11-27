package bg.runscore.service;

import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.CheckpointDto;
import bg.runscore.dto.CourseRecordDto;
import bg.runscore.dto.CreateRaceRequest;
import bg.runscore.dto.LeaderboardEntryDto;
import bg.runscore.dto.LiveStandingDto;
import bg.runscore.dto.RaceDetailDto;
import bg.runscore.dto.RaceDistanceDto;
import bg.runscore.dto.RaceEditionDto;
import bg.runscore.dto.RaceSummaryDto;
import bg.runscore.repository.RaceRepository;
import bg.runscore.repository.ResultRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class RaceService {

    private final RaceRepository raceRepository;
    private final ResultRepository resultRepository;

    public RaceService(RaceRepository raceRepository, ResultRepository resultRepository) {
        this.raceRepository = raceRepository;
        this.resultRepository = resultRepository;
    }

    public List<RaceSummaryDto> listRaces(String statusParam, String surfaceParam, String searchQuery) {
        RaceStatus status = (statusParam == null || statusParam.isBlank())
                ? null
                : RaceStatus.fromDbValue(statusParam);
        RaceSurface surface = (surfaceParam == null || surfaceParam.isBlank())
                ? null
                : RaceSurface.fromDbValue(surfaceParam);

        return raceRepository.findRaces(status, surface, searchQuery).stream()
                .map(this::toSummaryDto)
                .toList();
    }

    public RaceDetailDto getRaceDetail(String slug) {
        Race race = raceRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Race not found: " + slug));
        List<Checkpoint> checkpoints = raceRepository.findCheckpointsByRaceId(race.getId());
        List<RaceEditionDto> editions = raceRepository.findEditionsBySeriesId(race.getSeriesId());
        List<CourseRecordDto> courseRecords = raceRepository.findCourseRecordsBySeriesId(race.getSeriesId());
        return toDetailDto(race, checkpoints, editions, courseRecords);
    }

    public List<LeaderboardEntryDto> getLeaderboard(String slug, UUID distanceId, String gender, String searchQuery) {
        ensureRaceExists(slug);
        return resultRepository.findLeaderboard(slug, distanceId, gender, searchQuery);
    }

    public List<LiveStandingDto> getLiveStandings(String slug, UUID distanceId) {
        ensureRaceExists(slug);
        return resultRepository.findLiveStandings(slug, distanceId);
    }

    @Transactional
    public RaceDetailDto createRace(CreateRaceRequest request) {
        String baseSlug = BulgarianTransliterator.toSlug(request.name());
        String slug = raceRepository.findBySlug(baseSlug).isPresent()
                ? baseSlug + "-" + UUID.randomUUID().toString().substring(0, 6)
                : baseSlug;
        Race created = raceRepository.createRace(slug, request);
        List<Checkpoint> checkpoints = raceRepository.findCheckpointsByRaceId(created.getId());
        List<RaceEditionDto> editions = raceRepository.findEditionsBySeriesId(created.getSeriesId());
        List<CourseRecordDto> courseRecords = raceRepository.findCourseRecordsBySeriesId(created.getSeriesId());
        return toDetailDto(created, checkpoints, editions, courseRecords);
    }

    private void ensureRaceExists(String slug) {
        if (raceRepository.findBySlug(slug).isEmpty()) {
            throw new ResourceNotFoundException("Race not found: " + slug);
        }
    }

    private RaceSummaryDto toSummaryDto(Race race) {
        List<RaceDistanceDto> distanceDtos = race.getDistances().stream()
                .map(d -> toDistanceDto(race, d))
                .toList();
        return new RaceSummaryDto(
                race.getId(),
                race.getSlug(),
                race.getName(),
                race.getCity(),
                race.getRegion(),
                race.getStartDate(),
                race.getSurface().getDbValue(),
                race.getSurfaceBadge(),
                race.getStatus().getDbValue(),
                race.getOrganizerName(),
                race.calculateMaxDifficultyIndex(),
                race.getSeriesSlug(),
                race.getSeriesName(),
                race.getEditionYear(),
                race.getEditionsCount(),
                distanceDtos
        );
    }

    private RaceDetailDto toDetailDto(
            Race race,
            List<Checkpoint> checkpoints,
            List<RaceEditionDto> editions,
            List<CourseRecordDto> courseRecords
    ) {
        List<RaceDistanceDto> distanceDtos = race.getDistances().stream()
                .map(d -> toDistanceDto(race, d))
                .toList();
        List<CheckpointDto> checkpointDtos = checkpoints.stream()
                .map(cp -> new CheckpointDto(
                        cp.getId(),
                        cp.getRaceDistanceId(),
                        cp.getName(),
                        cp.getDistanceKm(),
                        cp.getOrderIndex()
                ))
                .toList();
        return new RaceDetailDto(
                race.getId(),
                race.getSlug(),
                race.getName(),
                race.getCity(),
                race.getRegion(),
                race.getStartDate(),
                race.getSurface().getDbValue(),
                race.getSurfaceBadge(),
                race.getStatus().getDbValue(),
                race.getOrganizerName(),
                race.getWebsiteUrl(),
                race.getRegistrationUrl(),
                race.getTimingSourceUrl(),
                race.calculateMaxDifficultyIndex(),
                race.getSeriesSlug(),
                race.getSeriesName(),
                race.getEditionYear(),
                race.getEditionsCount(),
                distanceDtos,
                checkpointDtos,
                editions,
                courseRecords
        );
    }

    private RaceDistanceDto toDistanceDto(Race race, RaceDistance distance) {
        return new RaceDistanceDto(
                distance.getId(),
                distance.getLabel(),
                distance.getDistanceKm(),
                distance.getElevationGainM(),
                // Polymorphic dispatch on RoadRace / TrailRace / TrackRace / CrossCountryRace!
                race.calculateDifficultyIndex(distance),
                distance.getStartTime(),
                distance.getRankingMode(),
                distance.getDurationMinutes()
        );
    }
}
