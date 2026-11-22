package bg.runscore.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Immutable Value Object encapsulating race durations in milliseconds.
 * Enforces positive-time invariants and handles HH:MM:SS parsing/formatting
 * (including 24h+ ultra-marathons) and pace calculations.
 */
public final class RaceTime implements Comparable<RaceTime> {

    private final long milliseconds;

    private RaceTime(long milliseconds) {
        if (milliseconds <= 0) {
            throw new IllegalArgumentException("Race time must be positive, got: " + milliseconds);
        }
        this.milliseconds = milliseconds;
    }

    public static RaceTime ofMillis(long milliseconds) {
        return new RaceTime(milliseconds);
    }

    /**
     * Parses "HH:MM:SS" or "MM:SS" strings into a validated RaceTime.
     */
    public static RaceTime parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Time string must not be blank");
        }
        String[] parts = raw.trim().split(":");
        long hours = 0;
        long minutes;
        long seconds;
        try {
            if (parts.length == 2) {
                minutes = Long.parseLong(parts[0]);
                seconds = Long.parseLong(parts[1]);
            } else if (parts.length == 3) {
                hours = Long.parseLong(parts[0]);
                minutes = Long.parseLong(parts[1]);
                seconds = Long.parseLong(parts[2]);
            } else {
                throw new IllegalArgumentException("Unsupported time format (expected MM:SS or HH:MM:SS): " + raw);
            }
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid numeric component in time: " + raw, ex);
        }

        if (hours < 0 || minutes < 0 || minutes >= 60 || seconds < 0 || seconds >= 60) {
            throw new IllegalArgumentException("Out-of-range time values in: " + raw);
        }
        long totalMs = (hours * 3600L + minutes * 60L + seconds) * 1000L;
        return new RaceTime(totalMs);
    }

    public long toMillis() {
        return milliseconds;
    }

    public String formatClock() {
        long hours = milliseconds / 3_600_000L;
        long minutes = (milliseconds % 3_600_000L) / 60_000L;
        long seconds = (milliseconds % 60_000L) / 1_000L;
        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }

    public String formatPacePerKm(BigDecimal distanceKm) {
        if (distanceKm == null || distanceKm.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Distance must be positive to compute pace");
        }
        BigDecimal totalSeconds = BigDecimal.valueOf(milliseconds)
                .divide(BigDecimal.valueOf(1000), 4, RoundingMode.HALF_UP);
        int secondsPerKm = totalSeconds
                .divide(distanceKm, 0, RoundingMode.HALF_UP)
                .intValue();
        int mins = secondsPerKm / 60;
        int secs = secondsPerKm % 60;
        return String.format("%d:%02d", mins, secs);
    }

    @Override
    public int compareTo(RaceTime other) {
        return Long.compare(this.milliseconds, other.milliseconds);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RaceTime that)) return false;
        return milliseconds == that.milliseconds;
    }

    @Override
    public int hashCode() {
        return Objects.hash(milliseconds);
    }

    @Override
    public String toString() {
        return formatClock();
    }
}
