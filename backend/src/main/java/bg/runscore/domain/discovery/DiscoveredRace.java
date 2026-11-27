package bg.runscore.domain.discovery;

import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record DiscoveredRace(
        String slug,
        String name,
        String city,
        String region,
        OffsetDateTime startDate,
        RaceSurface surface,
        RaceStatus status,
        String organizerName,
        String websiteUrl,
        String registrationUrl,
        String timingSourceUrl,
        List<DiscoveredDistance> distances
) {
    public record DiscoveredDistance(
            String label,
            BigDecimal distanceKm,
            int elevationGainM,
            String feedProviderKey,
            String feedSourceUrl,
            String rankingMode,
            Integer durationMinutes
    ) {
        public DiscoveredDistance(
                String label,
                BigDecimal distanceKm,
                int elevationGainM,
                String feedProviderKey,
                String feedSourceUrl
        ) {
            this(label, distanceKm, elevationGainM, feedProviderKey, feedSourceUrl, RaceDistance.RANKING_TIME, null);
        }
    }
}
