package bg.runscore.domain.model;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Concrete Race subclass for asphalt/city road events (5kmrun, marathons, half marathons).
 */
public class RoadRace extends Race {

    public RoadRace(
            UUID id,
            String slug,
            String name,
            String city,
            String region,
            OffsetDateTime startDate,
            RaceStatus status,
            String organizerName,
            String websiteUrl,
            String registrationUrl,
            String timingSourceUrl,
            List<RaceDistance> distances
    ) {
        super(id, slug, name, city, region, startDate, status,
                organizerName, websiteUrl, registrationUrl, timingSourceUrl, distances);
    }

    public RoadRace(
            UUID id,
            String slug,
            String name,
            String city,
            String region,
            OffsetDateTime startDate,
            RaceStatus status,
            String organizerName,
            String websiteUrl,
            String registrationUrl,
            String timingSourceUrl,
            List<RaceDistance> distances,
            UUID seriesId,
            String seriesSlug,
            String seriesName,
            int editionYear,
            int editionsCount
    ) {
        super(id, slug, name, city, region, startDate, status,
                organizerName, websiteUrl, registrationUrl, timingSourceUrl, distances,
                seriesId, seriesSlug, seriesName, editionYear, editionsCount);
    }

    @Override
    public RaceSurface getSurface() {
        return RaceSurface.ROAD;
    }

    @Override
    public String getSurfaceBadge() {
        return "Road";
    }

    @Override
    public int calculateDifficultyIndex(RaceDistance distance) {
        double km = distance.getDistanceKm().doubleValue();
        double elevationPenalty = distance.getElevationGainM() / 150.0;
        return (int) Math.round(km + elevationPenalty);
    }
}
