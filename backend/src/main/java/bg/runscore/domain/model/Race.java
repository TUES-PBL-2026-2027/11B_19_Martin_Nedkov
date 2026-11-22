package bg.runscore.domain.model;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Abstract base domain class representing a running event.
 * Demonstrates OOP Abstraction, Encapsulation, Inheritance, and Polymorphism
 * via concrete subclasses ({@link RoadRace}, {@link TrailRace}, {@link TrackRace}).
 */
public abstract class Race {

    private final UUID id;
    private final String slug;
    private final String name;
    private final String city;
    private final String region;
    private final OffsetDateTime startDate;
    private final RaceStatus status;
    private final String organizerName;
    private final String websiteUrl;
    private final String registrationUrl;
    private final String timingSourceUrl;
    private final List<RaceDistance> distances;

    protected Race(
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
        if (slug == null || slug.isBlank()) {
            throw new IllegalArgumentException("Race slug must not be blank");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Race name must not be blank");
        }
        if (city == null || city.isBlank()) {
            throw new IllegalArgumentException("Race city must not be blank");
        }
        this.id = Objects.requireNonNull(id, "id");
        this.slug = slug.trim();
        this.name = name.trim();
        this.city = city.trim();
        this.region = region;
        this.startDate = Objects.requireNonNull(startDate, "startDate");
        this.status = Objects.requireNonNull(status, "status");
        this.organizerName = organizerName;
        this.websiteUrl = websiteUrl;
        this.registrationUrl = registrationUrl;
        this.timingSourceUrl = timingSourceUrl;
        this.distances = distances == null ? List.of() : List.copyOf(distances);
    }

    /**
     * Polymorphic factory method instantiating the right Race subclass for the given surface.
     */
    public static Race create(
            UUID id,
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
            List<RaceDistance> distances
    ) {
        return switch (Objects.requireNonNull(surface, "surface")) {
            case ROAD -> new RoadRace(id, slug, name, city, region, startDate, status,
                    organizerName, websiteUrl, registrationUrl, timingSourceUrl, distances);
            case TRAIL -> new TrailRace(id, slug, name, city, region, startDate, status,
                    organizerName, websiteUrl, registrationUrl, timingSourceUrl, distances);
            case TRACK -> new TrackRace(id, slug, name, city, region, startDate, status,
                    organizerName, websiteUrl, registrationUrl, timingSourceUrl, distances);
        };
    }

    public abstract RaceSurface getSurface();

    public abstract String getSurfaceBadge();

    /**
     * Computes an effort/difficulty score for a given race distance.
     * Subclasses apply surface-specific formulas (e.g., mountain elevation weighting for trails).
     */
    public abstract int calculateDifficultyIndex(RaceDistance distance);

    public int calculateMaxDifficultyIndex() {
        return distances.stream()
                .mapToInt(this::calculateDifficultyIndex)
                .max()
                .orElse(0);
    }

    public UUID getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getCity() {
        return city;
    }

    public String getRegion() {
        return region;
    }

    public OffsetDateTime getStartDate() {
        return startDate;
    }

    public RaceStatus getStatus() {
        return status;
    }

    public String getOrganizerName() {
        return organizerName;
    }

    public String getWebsiteUrl() {
        return websiteUrl;
    }

    public String getRegistrationUrl() {
        return registrationUrl;
    }

    public String getTimingSourceUrl() {
        return timingSourceUrl;
    }

    public List<RaceDistance> getDistances() {
        return Collections.unmodifiableList(distances);
    }
}
