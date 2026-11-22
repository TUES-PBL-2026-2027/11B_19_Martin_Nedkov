package bg.runscore.domain;

import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.model.RoadRace;
import bg.runscore.domain.model.TrackRace;
import bg.runscore.domain.model.TrailRace;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RacePolymorphismTest {

    @Test
    void factoryCreatesConcreteSubclassesAndDispatchesDifficultyPolymorphically() {
        UUID raceId = UUID.randomUUID();
        RaceDistance twentyOneKmMountain = new RaceDistance(
                UUID.randomUUID(), raceId, "21.1 km", new BigDecimal("21.10"), 1200, OffsetDateTime.now()
        );

        Race road = Race.create(raceId, "road-test", "Sofia Half", "Sofia", "Sofia-grad",
                OffsetDateTime.now(), RaceSurface.ROAD, RaceStatus.UPCOMING,
                null, null, null, null, List.of(twentyOneKmMountain));
        Race trail = Race.create(raceId, "trail-test", "Vitosha Trail", "Sofia", "Sofia-grad",
                OffsetDateTime.now(), RaceSurface.TRAIL, RaceStatus.UPCOMING,
                null, null, null, null, List.of(twentyOneKmMountain));
        Race track = Race.create(raceId, "track-test", "National Track", "Sofia", "Sofia-grad",
                OffsetDateTime.now(), RaceSurface.TRACK, RaceStatus.UPCOMING,
                null, null, null, null, List.of(twentyOneKmMountain));

        assertThat(road).isInstanceOf(RoadRace.class);
        assertThat(trail).isInstanceOf(TrailRace.class);
        assertThat(track).isInstanceOf(TrackRace.class);

        // Same distance + elevation yields higher effort index for TrailRace than RoadRace and TrackRace
        assertThat(trail.calculateMaxDifficultyIndex())
                .isGreaterThan(road.calculateMaxDifficultyIndex())
                .isGreaterThan(track.calculateMaxDifficultyIndex());

        assertThat(road.getSurfaceBadge()).isEqualTo("Road");
        assertThat(trail.getSurfaceBadge()).isEqualTo("Trail");
        assertThat(track.getSurfaceBadge()).isEqualTo("Track");
    }
}
