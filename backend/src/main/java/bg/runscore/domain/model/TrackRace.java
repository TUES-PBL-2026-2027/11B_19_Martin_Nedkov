package bg.runscore.domain.model;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Concrete Race subclass for flat stadium track competitions.
 */
public class TrackRace extends Race {

    public TrackRace(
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

    public TrackRace(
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
        return RaceSurface.TRACK;
    }

    @Override
    public String getSurfaceBadge() {
        return "Track";
    }

    @Override
    public int calculateDifficultyIndex(RaceDistance distance) {
        return Math.max(1, (int) Math.round(distance.getDistanceKm().doubleValue() * 0.9));
    }
}
