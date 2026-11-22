package bg.runscore.domain.model;

import bg.runscore.domain.transliteration.BulgarianTransliterator;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Runner domain entity encapsulating identity normalization, ownership, Strava link state,
 * and GDPR privacy masking. Raw OAuth tokens are intentionally excluded.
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
    private final String bio;
    private final boolean hidden;
    private final UUID userId;
    private final OffsetDateTime claimedAt;
    private final Long stravaAthleteId;
    private final OffsetDateTime stravaConnectedAt;

    public Runner(
            UUID id,
            String slug,
            String fullName,
            String normalizedName,
            Gender gender,
            Integer birthYear,
            String city,
            String club,
            String bio,
            boolean hidden,
            UUID userId,
            OffsetDateTime claimedAt,
            Long stravaAthleteId,
            OffsetDateTime stravaConnectedAt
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
        this.bio = bio;
        this.hidden = hidden;
        this.userId = userId;
        this.claimedAt = claimedAt;
        this.stravaAthleteId = stravaAthleteId;
        this.stravaConnectedAt = stravaConnectedAt;
    }

    public String getDisplayName() {
        return hidden ? "Hidden Runner" : fullName;
    }

    public String getDisplayClub() {
        return hidden ? null : club;
    }

    public String getDisplayBio() {
        return hidden ? null : bio;
    }

    public boolean isStravaConnected() {
        return stravaAthleteId != null;
    }

    public boolean isClaimed() {
        return userId != null;
    }

    public boolean isOwnedBy(UUID actorUserId) {
        return actorUserId != null && actorUserId.equals(userId);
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

    public String getBio() {
        return bio;
    }

    public boolean isHidden() {
        return hidden;
    }

    public UUID getUserId() {
        return userId;
    }

    public OffsetDateTime getClaimedAt() {
        return claimedAt;
    }

    public Long getStravaAthleteId() {
        return stravaAthleteId;
    }

    public OffsetDateTime getStravaConnectedAt() {
        return stravaConnectedAt;
    }
}
