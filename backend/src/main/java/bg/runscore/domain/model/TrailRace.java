package bg.runscore.domain.model;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Concrete Race subclass for mountain and off-road trail events (Vitosha 100, Pirin Ultra).
 * Applies ITRA-inspired effort-km weighting (100m climb ≈ 1 km) plus a technical terrain multiplier.
 */
public class TrailRace extends Race {

    private static final double TRAIL_TERRAIN_MULTIPLIER = 1.15;

    public TrailRace(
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

    public TrailRace(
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
        return RaceSurface.TRAIL;
    }

    @Override
    public String getSurfaceBadge() {
        return "Trail";
    }

    @Override
    public int calculateDifficultyIndex(RaceDistance distance) {
        double km = distance.getDistanceKm().doubleValue();
        double effortKm = km + (distance.getElevationGainM() / 100.0);
        return (int) Math.round(effortKm * TRAIL_TERRAIN_MULTIPLIER);
    }
}
