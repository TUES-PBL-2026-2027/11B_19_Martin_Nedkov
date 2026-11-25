package bg.runscore.domain.ranking;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Computes RunHub Performance Index (% of World Top-10 average & 0-1000 points),
 * Male <-> Female equivalent times, cross-distance equivalent times, and trail
 * elevation-adjusted effort kilometers.
 */
public final class PerformanceIndexCalculator {

    public record ReferenceDiscipline(
            String key,
            String label,
            double distanceKm,
            long maleRefSeconds,
            long femaleRefSeconds
    ) {
        public double genderFactor() {
            return (double) femaleRefSeconds / (double) maleRefSeconds;
        }
    }

    // World Top-10 average baselines (aligned with AUB / World Athletics road & ultra benchmarks)
    public static final List<ReferenceDiscipline> REFERENCES = List.of(
            new ReferenceDiscipline("5k", "5 km", 5.0, 759L, 842L),           // 12:39 / 14:02
            new ReferenceDiscipline("10k", "10 km", 10.0, 1583L, 1743L),      // 26:23 / 29:03
            new ReferenceDiscipline("half", "21.1 km", 21.1, 3445L, 3809L),   // 57:25 / 1:03:29
            new ReferenceDiscipline("marathon", "42.2 km", 42.2, 7253L, 7968L), // 2:00:53 / 2:12:48
            new ReferenceDiscipline("50k", "50 km", 50.0, 9523L, 10794L),     // 2:38:43 / 2:59:54
            new ReferenceDiscipline("100k", "100 km", 100.0, 22085L, 25150L)  // 6:08:05 / 6:59:10
    );

    private static final double RIEGEL_EXPONENT = 1.06;

    private PerformanceIndexCalculator() {
    }

    /**
     * ITRA-inspired effort-kilometers: adds 1 flat km per 100 m positive elevation gain
     * for hilly/trail courses (>= 100 m gain).
     */
    public static double effortDistanceKm(double distanceKm, int elevationGainM) {
        if (distanceKm <= 0) {
            throw new IllegalArgumentException("Distance must be positive");
        }
        if (elevationGainM < 100) {
            return distanceKm;
        }
        return distanceKm + (elevationGainM / 100.0);
    }

    /**
     * Interpolates World Top-10 reference time (in seconds) for any distance & gender.
     */
    public static double referenceTimeSeconds(Gender gender, double distanceKm) {
        if (distanceKm <= 0) {
            throw new IllegalArgumentException("Distance must be positive");
        }
        boolean female = gender == Gender.F;

        ReferenceDiscipline nearest = REFERENCES.get(0);
        double bestDiff = Math.abs(Math.log(distanceKm / nearest.distanceKm()));
        for (ReferenceDiscipline ref : REFERENCES) {
            if (Math.abs(ref.distanceKm() - distanceKm) <= 0.15) {
                return female ? ref.femaleRefSeconds() : ref.maleRefSeconds();
            }
            double diff = Math.abs(Math.log(distanceKm / ref.distanceKm()));
            if (diff < bestDiff) {
                bestDiff = diff;
                nearest = ref;
            }
        }

        double baseSec = female ? nearest.femaleRefSeconds() : nearest.maleRefSeconds();
        return baseSec * Math.pow(distanceKm / nearest.distanceKm(), RIEGEL_EXPONENT);
    }

    /**
     * Performance percentage relative to the gender's World Top-10 average (e.g. 72.4%).
     * Higher is stronger; allows fair M vs F comparison on a unified ranking table.
     */
    public static double computePerformancePct(
            Gender gender,
            double distanceKm,
            int elevationGainM,
            long finishTimeMs
    ) {
        if (finishTimeMs <= 0 || distanceKm <= 0) {
            return 0.0;
        }
        double effortKm = effortDistanceKm(distanceKm, elevationGainM);
        double refSeconds = referenceTimeSeconds(gender, effortKm);
        double actualSeconds = finishTimeMs / 1000.0;
        double rawPct = (refSeconds / actualSeconds) * 100.0;
        double clamped = Math.min(rawPct, 105.0);
        return BigDecimal.valueOf(clamped).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    public static int toIndexPoints(double performancePct) {
        return (int) Math.round(Math.max(0.0, performancePct) * 10.0);
    }

    public static String tierLabel(double performancePct) {
        if (performancePct >= 90.0) return "World Class";
        if (performancePct >= 80.0) return "Elite";
        if (performancePct >= 70.0) return "National";
        if (performancePct >= 60.0) return "Competitive";
        if (performancePct >= 50.0) return "Club";
        return "Recreational";
    }

    /**
     * Computes gender ratio factor (femaleRef / maleRef) for a given distance.
     */
    public static double genderFactor(double distanceKm) {
        double mRef = referenceTimeSeconds(Gender.M, distanceKm);
        double fRef = referenceTimeSeconds(Gender.F, distanceKm);
        return fRef / mRef;
    }

    /**
     * Converts a finish time to the opposite gender's equivalent time at the same performance level.
     */
    public static long convertOppositeGenderTimeMs(long finishTimeMs, Gender gender, double distanceKm) {
        if (finishTimeMs <= 0) {
            return 0L;
        }
        double factor = genderFactor(distanceKm);
        double converted = gender == Gender.F
                ? finishTimeMs / factor
                : finishTimeMs * factor;
        return Math.max(1000L, Math.round(converted));
    }

    /**
     * Converts a performance % into an equivalent finish time at any target distance & gender.
     */
    public static long equivalentTimeMs(double performancePct, Gender targetGender, double targetDistanceKm) {
        if (performancePct <= 0.0) {
            return 0L;
        }
        double refSeconds = referenceTimeSeconds(targetGender, targetDistanceKm);
        double equivSeconds = refSeconds / (performancePct / 100.0);
        return Math.max(1000L, Math.round(equivSeconds * 1000.0));
    }

    public static String formatClockOrDash(long timeMs) {
        if (timeMs <= 0L) {
            return "—";
        }
        return RaceTime.ofMillis(timeMs).formatClock();
    }

    public static double resolveTargetDistanceKm(String key) {
        if (key == null || key.isBlank()) {
            return 10.0;
        }
        return switch (key.trim().toLowerCase()) {
            case "5k" -> 5.0;
            case "10k" -> 10.0;
            case "half", "21k", "21.1k" -> 21.1;
            case "marathon", "42k", "42.2k" -> 42.2;
            case "50k" -> 50.0;
            case "100k" -> 100.0;
            default -> 10.0;
        };
    }
}
