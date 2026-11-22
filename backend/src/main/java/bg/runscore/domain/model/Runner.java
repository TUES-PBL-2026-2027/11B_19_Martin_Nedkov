package bg.runscore.domain.model;

import bg.runscore.domain.transliteration.BulgarianTransliterator;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Runner domain entity encapsulating identity normalization and GDPR privacy masking.
 */
public class Runner {

    private final UUID id;
    private final String slug;
    private final String fullName;
    private final String normalizedName;
    private final Gender gender;
    private final Integer birthYear;
    private final String city;
    private final String club;
    private final boolean hidden;
    private final OffsetDateTime claimedAt;

    public Runner(
            UUID id,
            String slug,
            String fullName,
            String normalizedName,
            Gender gender,
            Integer birthYear,
            String city,
            String club,
            boolean hidden,
            OffsetDateTime claimedAt
    ) {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Runner full name must not be blank");
        }
        this.id = Objects.requireNonNull(id, "id");
        this.slug = Objects.requireNonNull(slug, "slug");
        this.fullName = fullName.trim();
        this.normalizedName = (normalizedName == null || normalizedName.isBlank())
                ? BulgarianTransliterator.normalizeName(fullName)
                : normalizedName.trim();
        this.gender = Objects.requireNonNull(gender, "gender");
        this.birthYear = birthYear;
        this.city = city;
        this.club = club;
        this.hidden = hidden;
        this.claimedAt = claimedAt;
    }

    /**
     * Respects GDPR opt-out privacy when presenting runner identity publicly.
     */
    public String getDisplayName() {
        return hidden ? "Hidden Runner" : fullName;
    }

    public String getDisplayClub() {
        return hidden ? null : club;
    }

    public UUID getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getFullName() {
        return fullName;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public Gender getGender() {
        return gender;
    }

    public Integer getBirthYear() {
        return birthYear;
    }

    public String getCity() {
        return city;
    }

    public String getClub() {
        return club;
    }

    public boolean isHidden() {
        return hidden;
    }

    public OffsetDateTime getClaimedAt() {
        return claimedAt;
    }
}
