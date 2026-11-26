package bg.runscore.domain.model;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Concrete Race subclass for cross-country events (park/grass/mud circuits and БФЛА cross-country nationals).
 * Applies an off-road footing multiplier (1.08) plus moderate climb weighting.
 */
public class CrossCountryRace extends Race {

    private static final double CROSS_COUNTRY_TERRAIN_MULTIPLIER = 1.08;

    public CrossCountryRace(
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

    public CrossCountryRace(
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
        return RaceSurface.CROSS_COUNTRY;
    }

    @Override
    public String getSurfaceBadge() {
        return "Cross Country";
    }

    @Override
    public int calculateDifficultyIndex(RaceDistance distance) {
        double km = distance.getDistanceKm().doubleValue();
        double effortKm = km + (distance.getElevationGainM() / 120.0);
        return Math.max(1, (int) Math.round(effortKm * CROSS_COUNTRY_TERRAIN_MULTIPLIER));
    }
}
