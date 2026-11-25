package bg.runscore.domain.strava;

import bg.runscore.domain.transliteration.BulgarianTransliterator;
import bg.runscore.dto.RunnerHistoryDto;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Pure domain verification logic for matching a Strava athlete's GPS-recorded runs
 * against a runner's official race history on RunHub.
 */
public final class StravaClaimMatcher {

    public record StravaActivitySample(
            String sportType,
            boolean manual,
            double distanceMeters,
            LocalDate startDateLocal
    ) {
    }

    private StravaClaimMatcher() {
    }

    /**
     * Returns true if at least one non-manual GPS running activity matches an official race
     * by date (±1 day for timezone offset) and distance (±12%, minimum ±400 m for GPS drift).
     */
    public static boolean matchesRaceHistory(
            List<StravaActivitySample> activities,
            List<RunnerHistoryDto> history
    ) {
        if (activities == null || activities.isEmpty() || history == null || history.isEmpty()) {
            return false;
        }

        for (StravaActivitySample activity : activities) {
            if (activity == null || activity.manual() || activity.startDateLocal() == null) {
                continue;
            }
            if (!isRunningActivity(activity.sportType())) {
                continue;
            }
            double actKm = activity.distanceMeters() / 1000.0;
            if (actKm <= 0.5) {
                continue;
            }

            for (RunnerHistoryDto race : history) {
                if (race == null || race.startDate() == null || race.distanceKm() == null) {
                    continue;
                }
                LocalDate raceDate = race.startDate().toLocalDate();
                long dayDiff = Math.abs(ChronoUnit.DAYS.between(activity.startDateLocal(), raceDate));
                if (dayDiff > 1) {
                    continue;
                }

                double raceKm = race.distanceKm().doubleValue();
                double toleranceKm = Math.max(0.4, raceKm * 0.12);
                if (Math.abs(actKm - raceKm) <= toleranceKm) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Fallback verification when a runner profile has no official races yet:
     * compares normalized Strava athlete name against normalized runner name (Cyrillic ↔ Latin safe).
     */
    public static boolean matchesAthleteName(String firstName, String lastName, String runnerNormalizedName) {
        if (runnerNormalizedName == null || runnerNormalizedName.isBlank()) {
            return false;
        }
        String combined = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
        if (combined.isBlank()) {
            return false;
        }
        String normalizedStrava = BulgarianTransliterator.normalizeName(combined);
        return normalizedStrava.equals(runnerNormalizedName.trim().toLowerCase());
    }

    private static boolean isRunningActivity(String sportType) {
        if (sportType == null) return false;
        return sportType.equalsIgnoreCase("Run")
                || sportType.equalsIgnoreCase("TrailRun")
                || sportType.equalsIgnoreCase("VirtualRun");
    }
}
