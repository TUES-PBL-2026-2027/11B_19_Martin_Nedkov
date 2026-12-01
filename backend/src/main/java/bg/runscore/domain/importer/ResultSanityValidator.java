package bg.runscore.domain.importer;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.transliteration.BulgarianTransliterator;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure domain ingestion quality guard ensuring non-running disciplines (cycling, MTB, duathlon,
 * triathlon, relays) and physically impossible sub-world-record times never pollute running results.
 */
public final class ResultSanityValidator {

    private static final List<String> NON_RUNNING_KEYWORDS = List.of(
            "bike", "e-bike", "ebike", "mtb", "emtb", "e-mtb", "cycling", "bicycle", "velo",
            "gran fondo", "medio fondo", "giro", "gravel", "brevet", "бревет",
            "вело", "колоезд", "колокрос", "koloezd", "kolokros", "cyclocross", "маунтин байк", "байк", "баик",
            "мтб", "мтв", "emtv", "e-mtv",
            "downhill", "enduro", "xco", "xcm", "xsm", "last ride",
            "duatlon", "duathlon", "дуатлон",
            "triathlon", "triatlon", "триатлон", "tri legend", "aquathlon", "акватлон", "swimrun",
            "олимпийска дистанция", "спринтова дистанция",
            "ски и дъски", "snowboard", "сноуборд", "ски алпиниз",
            "relay", "щафета", "shhafeta", "business run", "бизнес рън",
            "swim", "плув",
            "уличен фитнес", "street fitness", "фитнес", "fitness",
            "спортно ходене", "race walk", "racewalk",
            "спици и бодли", "спици", "чудобой", "три екстрийм", "ride or run",
            "canicross", "каникрос", "dog", "поход", "hike"
    );

    private static final List<String> TIMED_OR_BACKYARD_KEYWORDS = List.of(
            "backyard", "last man standing", "стената run", "часово бягане", "24h", "12h", "48h"
    );

    private static final List<String> EXPLICIT_RUNNING_KEYWORDS = List.of(
            "run", "trail", "marathon", "half", "byagane", "бягане",
            "маратон", "трейл", "крос", "ultra", "ултра", "sprint", "спринт"
    );

    private static final List<String> YOUTH_OR_KIDS_KEYWORDS = List.of(
            "kids", "child", "children", "junior", "youth",
            "детск", "деца", "юнош", "девойк", "момчет", "момичет",
            "учениц", "малки", "бебе", "под 18", "до 18", "under 18",
            "under-18", "<18", "< 18", "0-17"
    );

    private static final Pattern UNDER_AGE_TOKEN = Pattern.compile("^u(\\d{1,2})$");
    private static final Pattern GENDER_YOUTH_TOKEN = Pattern.compile("^[mfмж](\\d{1,2})$");

    private static final Pattern NON_LETTER_DIGIT = Pattern.compile("[^a-zа-я0-9]+", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final long MAX_PLAUSIBLE_TIME_MS = 72L * 3600L * 1000L; // 72 hours (even 200+ km ultras)

    private static final Set<String> ANONYMOUS_PLACEHOLDER_NAMES = Set.of(
            "begach", "anonimen", "anonimen begach", "neizvesten", "neizvesten begach",
            "unknown", "unknown runner", "anonymous", "anonymous runner",
            "runner", "gost", "guest", "bez ime", "uchastnik", "participant", "n a", "none"
    );

    private ResultSanityValidator() {
    }

    /**
     * Returns true if a runner's full name is an unregistered/anonymous timing placeholder
     * (e.g. "Бегач" for unregistered bib #0 on 5kmrun.bg, "Unknown", "Anonymous", "Guest").
     */
    public static boolean isAnonymousPlaceholderName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return true;
        }
        String normalized = BulgarianTransliterator.normalizeName(fullName);
        if (normalized.isEmpty() || ANONYMOUS_PLACEHOLDER_NAMES.contains(normalized)) {
            return true;
        }
        return normalized.matches("^(begach|runner|unknown|anonymous|guest|gost|uchastnik|participant)\\s*\\d+$");
    }

    /**
     * Returns true if a route label, URL slug, or category clearly refers to a non-running discipline.
     */
    public static boolean isNonRunningRoute(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : NON_RUNNING_KEYWORDS) {
            if (containsKeyword(lower, kw)) {
                return true;
            }
        }
        // Catch standalone "DH" (Downhill MTB), "UCI" (cycling), "Ski", "Tri" (Triathlon), and "MTV" (Cyrillic МТВ = MTB) tokens
        for (String token : NON_LETTER_DIGIT.split(lower)) {
            if (token.equals("dh") || token.equals("uci") || token.equals("ski") || token.equals("ски")
                    || token.equals("mtv") || token.equals("tri")
                    || (token.endsWith("tri") && token.length() >= 6 && !token.contains("trail"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if a route/event title denotes a fixed-time (6h/12h/24h/48h) or Backyard Ultra
     * endurance running format ranked by total distance / laps covered rather than lowest time.
     */
    public static boolean isTimedOrBackyardRace(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : TIMED_OR_BACKYARD_KEYWORDS) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        for (String token : NON_LETTER_DIGIT.split(lower)) {
            if (token.equals("6h") || token.equals("12h") || token.equals("24h") || token.equals("48h")
                    || token.equals("6ч") || token.equals("12ч") || token.equals("24ч") || token.equals("48ч")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sanity gate for distance-ranked endurance races (6h/12h/24h timed runs & Backyard Ultras):
     * requires a positive plausible running distance achieved (<= 500 km) and non-cycling pace.
     */
    public static boolean isPlausibleDistanceAchieved(BigDecimal distanceAchievedKm, RaceTime finishTime) {
        if (distanceAchievedKm == null
                || distanceAchievedKm.compareTo(BigDecimal.ZERO) <= 0
                || distanceAchievedKm.compareTo(new BigDecimal("500")) > 0) {
            return false;
        }
        if (finishTime == null) {
            return true;
        }
        return isPlausibleRunningTime(distanceAchievedKm, finishTime);
    }

    /**
     * Returns true if an event title mentions cycling/multi-sport (e.g. "Bike & Run", "Duathlon").
     */
    public static boolean hasNonRunningSportKeyword(String title) {
        return isNonRunningRoute(title);
    }

    /**
     * Returns true if a race distance label or age category represents a kids' or minor (<18) division.
     * Deliberately avoids matching adult ranges such as "M18-29", "F18-39", or "18+".
     */
    public static boolean isYouthOrKidsCategory(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : YOUTH_OR_KIDS_KEYWORDS) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        for (String token : NON_LETTER_DIGIT.split(lower)) {
            if (token.equals("kid") || token.equals("kids")) {
                return true;
            }
            var underMatcher = UNDER_AGE_TOKEN.matcher(token);
            if (underMatcher.matches()) {
                int maxAge = Integer.parseInt(underMatcher.group(1));
                if (maxAge <= 18) {
                    return true;
                }
            }
            var genderYouthMatcher = GENDER_YOUTH_TOKEN.matcher(token);
            if (genderYouthMatcher.matches()) {
                int age = Integer.parseInt(genderYouthMatcher.group(1));
                if (age > 0 && age < 18) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns true if a runner's birth year indicates they are under 18 in the given reference year.
     */
    public static boolean isMinorBirthYear(Integer birthYear, int referenceYear) {
        return birthYear != null && (referenceYear - birthYear) < 18;
    }

    /**
     * GDPR Recital 38 & CPDP protection: excludes minors (<18) and kids' races from public ingestion.
     */
    public static boolean isMinorResult(
            String distanceLabel,
            String category,
            Integer birthYear,
            int referenceYear
    ) {
        return isYouthOrKidsCategory(distanceLabel)
                || isYouthOrKidsCategory(category)
                || isMinorBirthYear(birthYear, referenceYear);
    }

    /**
     * Returns true if a route or event text explicitly identifies a running discipline.
     */
    public static boolean hasExplicitRunningKeyword(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : EXPLICIT_RUNNING_KEYWORDS) {
            if (containsKeyword(lower, kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * World-Record Pace Sanity Gate.
     * Rejects finish times faster than ~93% of World Record running pace for the given distance,
     * which catches misclassified cycling routes and corrupted chip splits while allowing minor
     * short-course GPS variance for legitimate elite runners.
     */
    public static boolean isPlausibleRunningTime(BigDecimal distanceKm, RaceTime finishTime) {
        return isPlausibleRunningTime(distanceKm, Gender.M, finishTime);
    }

    public static boolean isPlausibleRunningTime(BigDecimal distanceKm, Gender gender, RaceTime finishTime) {
        if (finishTime == null) {
            return true; // DNF / DNS / registered rows have null finish time
        }
        long ms = finishTime.toMillis();
        if (ms <= 0 || ms > MAX_PLAUSIBLE_TIME_MS) {
            return false;
        }
        if (distanceKm == null || distanceKm.compareTo(BigDecimal.ZERO) <= 0) {
            return true;
        }

        double km = distanceKm.doubleValue();
        double secondsPerKm = (ms / 1000.0) / km;
        double minSecondsPerKm = minPlausibleSecondsPerKm(km, gender);
        return secondsPerKm >= minSecondsPerKm;
    }

    /**
     * Guards against corrupted chip/net times (e.g. a runner crossing the finish mat twice,
     * starting late without crossing the start mat properly, or timing software clock glitches).
     * Falls back to {@code gunTime} whenever {@code chipTime} is slower than gun by >5s,
     * faster than gun by >8 min, or causes a rank > 1 finisher to beat the official winner.
     */
    public static RaceTime selectReliableFinishTime(
            RaceTime gunTime,
            RaceTime chipTime,
            Integer officialRank,
            RaceTime officialWinnerTime
    ) {
        if (chipTime == null) {
            return gunTime;
        }
        if (gunTime == null) {
            return chipTime;
        }
        long chipMs = chipTime.toMillis();
        if (chipMs <= 0) {
            return gunTime;
        }
        long deltaMs = gunTime.toMillis() - chipMs;
        if (deltaMs < -5_000L || deltaMs > 480_000L) {
            return gunTime;
        }
        if (officialRank != null && officialRank > 1) {
            if (officialWinnerTime != null
                    && gunTime.toMillis() >= officialWinnerTime.toMillis()
                    && chipMs < officialWinnerTime.toMillis()) {
                return gunTime;
            }
            if (officialRank <= 50 && deltaMs > 180_000L) {
                return gunTime;
            }
        }
        return chipTime;
    }

    /**
     * Checks that the fastest finisher (#1 Place) of a fixed-distance race isn't impossibly slow
     * (which happens when a 6h/12h/24h timed ultra or backyard ultra gets imported under a fallback
     * 10 km label, making the earliest 5-hour dropout appear as #1 at 30:00 /km).
     */
    public static boolean isPlausibleWinnerTime(BigDecimal distanceKm, long fastestFinishMs) {
        if (distanceKm == null || distanceKm.compareTo(BigDecimal.ZERO) <= 0 || fastestFinishMs <= 0) {
            return true;
        }
        double km = distanceKm.doubleValue();
        double secondsPerKm = (fastestFinishMs / 1000.0) / km;
        // Even on a brutal vertical mountain climb, #1 Place finishes well under 18:00 /km (or 14:00 /km for <=15 km)
        double maxWinnerSecondsPerKm = km <= 15.0 ? 840.0 : (km <= 50.0 ? 1080.0 : 1320.0);
        return secondsPerKm <= maxWinnerSecondsPerKm;
    }

    public static double minPlausibleSecondsPerKm(double km) {
        return minPlausibleSecondsPerKm(km, Gender.M);
    }

    public static double minPlausibleSecondsPerKm(double km, Gender gender) {
        if (gender == Gender.F) {
            if (km < 1.0) return 118.0;   // 1:58 /km (Women 400m/800m sprint)
            if (km < 1.8) return 145.0;   // 2:25 /km (Women 1500m WR = 2:32/km)
            if (km < 4.0) return 158.0;   // 2:38 /km (Women 3000m WR = 2:42/km)
            if (km < 10.0) return 165.0;  // 2:45 /km (Women 5K WR = 13:54 -> 2:46.8/km)
            if (km < 21.0) return 172.0;  // 2:52 /km (Women 10K WR = 28:46 -> 2:52.6/km)
            if (km < 42.0) return 179.0;  // 2:59 /km (Women Half WR = 1:02:52 -> 2:58.7/km; catches 1:02:28 DSQ/short-course)
            return 185.0;                 // 3:05 /km (Women Marathon WR = 2:09:56 -> 3:04.7/km)
        }
        if (km < 1.0) {
            return 105.0;  // 1:45 /km (400m/800m sprint)
        }
        if (km < 1.8) {
            return 130.0;  // 2:10 /km (1000m-1500m; 1500m WR = 2:17/km)
        }
        if (km < 4.0) {
            return 140.0;  // 2:20 /km (2000m WR = 2:21.5/km, 3000m WR = 2:25.7/km)
        }
        if (km < 10.0) {
            return 145.0;  // 2:25 /km (5K WR = 2:31/km)
        }
        if (km < 21.0) {
            return 157.0;  // 2:37 /km (10K WR = 2:38.4/km -> 26:24; rejects impossible 25:20 chip errors)
        }
        if (km < 42.0) {
            return 160.0;  // 2:40 /km (Half Marathon WR = 2:43/km)
        }
        return 168.0;      // 2:48 /km (Marathon WR = 2:51/km)
    }

    private static boolean containsKeyword(String lowerText, String keyword) {
        if (keyword.length() >= 4 && !keyword.equals("bike") && !keyword.equals("swim")
                && !keyword.equals("hike") && !keyword.equals("velo")) {
            return lowerText.contains(keyword);
        }
        String[] tokens = NON_LETTER_DIGIT.split(lowerText);
        for (String token : tokens) {
            if (token.equals(keyword) || token.startsWith(keyword)) {
                return true;
            }
        }
        return false;
    }
}
