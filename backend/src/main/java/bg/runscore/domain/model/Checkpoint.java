package bg.runscore.domain.model;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

public class Checkpoint {

    private final UUID id;
    private final UUID raceDistanceId;
    private final String name;
    private final BigDecimal distanceKm;
    private final int orderIndex;

    public Checkpoint(UUID id, UUID raceDistanceId, String name, BigDecimal distanceKm, int orderIndex) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Checkpoint name must not be blank");
        }
        if (orderIndex <= 0) {
            throw new IllegalArgumentException("Checkpoint orderIndex must be positive");
        }
        this.id = Objects.requireNonNull(id, "id");
        this.raceDistanceId = Objects.requireNonNull(raceDistanceId, "raceDistanceId");
        this.name = name.trim();
        this.distanceKm = Objects.requireNonNull(distanceKm, "distanceKm");
        this.orderIndex = orderIndex;
    }

    public UUID getId() {
        return id;
    }

    public UUID getRaceDistanceId() {
        return raceDistanceId;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getDistanceKm() {
        return distanceKm;
    }

    public int getOrderIndex() {
        return orderIndex;
    }
}
