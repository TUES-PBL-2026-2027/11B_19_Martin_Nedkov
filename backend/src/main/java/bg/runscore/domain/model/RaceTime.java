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
     * Parses "HH:MM:SS", "MM:SS", or fractional-second track formats ("14:32.45", "01:19:12.5")
     * into a validated RaceTime.
     */
    public static RaceTime parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Time string must not be blank");
        }
        String cleaned = raw.trim().replace(',', '.');
        String[] parts = cleaned.split(":");
        long hours = 0;
        long minutes;
        long seconds;
        long millis = 0;
        try {
            String secPart;
            if (parts.length == 2) {
                minutes = Long.parseLong(parts[0].trim());
                secPart = parts[1].trim();
            } else if (parts.length == 3) {
                hours = Long.parseLong(parts[0].trim());
                minutes = Long.parseLong(parts[1].trim());
                secPart = parts[2].trim();
            } else {
                throw new IllegalArgumentException("Unsupported time format (expected MM:SS or HH:MM:SS): " + raw);
            }

            int dot = secPart.indexOf('.');
            if (dot >= 0) {
                seconds = Long.parseLong(secPart.substring(0, dot));
                String frac = secPart.substring(dot + 1);
                if (!frac.isEmpty()) {
                    if (frac.length() == 1) {
                        millis = Long.parseLong(frac) * 100L;
                    } else if (frac.length() == 2) {
                        millis = Long.parseLong(frac) * 10L;
                    } else {
                        millis = Long.parseLong(frac.substring(0, 3));
                    }
                }
            } else {
                seconds = Long.parseLong(secPart);
            }
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid numeric component in time: " + raw, ex);
        }

        if (hours < 0 || minutes < 0 || minutes >= 60 || seconds < 0 || seconds >= 60 || millis < 0 || millis >= 1000) {
            throw new IllegalArgumentException("Out-of-range time values in: " + raw);
        }
        long totalMs = (hours * 3600L + minutes * 60L + seconds) * 1000L + millis;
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
