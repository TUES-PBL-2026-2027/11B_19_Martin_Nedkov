package bg.runscore.domain.importer;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.transliteration.BulgarianTransliterator;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

    private static final Map<String, String> COUNTRY_TO_IOC = Map.ofEntries(
            Map.entry("BG", "BUL"), Map.entry("BGR", "BUL"), Map.entry("BUL", "BUL"),
            Map.entry("BULGARIA", "BUL"), Map.entry("БЪЛГАРИЯ", "BUL"),
            Map.entry("KE", "KEN"), Map.entry("KENYA", "KEN"),
            Map.entry("ET", "ETH"), Map.entry("ETHIOPIA", "ETH"),
            Map.entry("MA", "MAR"), Map.entry("MOROCCO", "MAR"),
            Map.entry("TR", "TUR"), Map.entry("TURKEY", "TUR"), Map.entry("TURKIYE", "TUR"),
            Map.entry("GR", "GRE"), Map.entry("GREECE", "GRE"),
            Map.entry("RO", "ROU"), Map.entry("ROMANIA", "ROU"),
            Map.entry("RS", "SRB"), Map.entry("SERBIA", "SRB"),
            Map.entry("MK", "MKD"), Map.entry("NORTH MACEDONIA", "MKD"),
            Map.entry("UA", "UKR"), Map.entry("UKRAINE", "UKR"),
            Map.entry("RU", "RUS"), Map.entry("RUSSIA", "RUS"),
            Map.entry("HU", "HUN"), Map.entry("HUNGARY", "HUN"),
            Map.entry("GB", "GBR"), Map.entry("UK", "GBR"), Map.entry("GREAT BRITAIN", "GBR"),
            Map.entry("US", "USA"), Map.entry("UNITED STATES", "USA"),
            Map.entry("DE", "GER"), Map.entry("GERMANY", "GER"),
            Map.entry("FR", "FRA"), Map.entry("FRANCE", "FRA"),
            Map.entry("IT", "ITA"), Map.entry("ITALY", "ITA"),
            Map.entry("ES", "ESP"), Map.entry("SPAIN", "ESP"),
            Map.entry("PL", "POL"), Map.entry("POLAND", "POL"),
            Map.entry("NL", "NED"), Map.entry("NETHERLANDS", "NED"),
            Map.entry("BE", "BEL"), Map.entry("BELGIUM", "BEL"),
            Map.entry("CH", "SUI"), Map.entry("SWITZERLAND", "SUI"),
            Map.entry("AT", "AUT"), Map.entry("AUSTRIA", "AUT"),
            Map.entry("CZ", "CZE"), Map.entry("CZECHIA", "CZE"),
            Map.entry("SK", "SVK"), Map.entry("SLOVAKIA", "SVK"),
            Map.entry("HR", "CRO"), Map.entry("CROATIA", "CRO"),
            Map.entry("SI", "SLO"), Map.entry("SLOVENIA", "SLO"),
            Map.entry("IL", "ISR"), Map.entry("ISRAEL", "ISR"),
            Map.entry("MD", "MDA"), Map.entry("MOLDOVA", "MDA"),
            Map.entry("BY", "BLR"), Map.entry("BELARUS", "BLR"),
            Map.entry("UG", "UGA"), Map.entry("UGANDA", "UGA"),
            Map.entry("TZ", "TAN"), Map.entry("TANZANIA", "TAN"),
            Map.entry("ZA", "RSA"), Map.entry("SOUTH AFRICA", "RSA"),
            Map.entry("ZW", "ZIM"), Map.entry("ZIMBABWE", "ZIM"),
            Map.entry("ER", "ERI"), Map.entry("ERITREA", "ERI"),
            Map.entry("PT", "POR"), Map.entry("PORTUGAL", "POR"),
            Map.entry("SE", "SWE"), Map.entry("SWEDEN", "SWE"),
            Map.entry("NO", "NOR"), Map.entry("NORWAY", "NOR"),
            Map.entry("DK", "DEN"), Map.entry("DENMARK", "DEN"),
            Map.entry("FI", "FIN"), Map.entry("FINLAND", "FIN"),
            Map.entry("IE", "IRL"), Map.entry("IRELAND", "IRL"),
            Map.entry("CY", "CYP"), Map.entry("CYPRUS", "CYP"),
            Map.entry("AL", "ALB"), Map.entry("ALBANIA", "ALB"),
            Map.entry("BA", "BIH"), Map.entry("BOSNIA", "BIH"),
            Map.entry("ME", "MNE"), Map.entry("MONTENEGRO", "MNE"),
            Map.entry("JP", "JPN"), Map.entry("JAPAN", "JPN"),
            Map.entry("CA", "CAN"), Map.entry("CANADA", "CAN"),
            Map.entry("AU", "AUS"), Map.entry("AUSTRALIA", "AUS"),
            Map.entry("BR", "BRA"), Map.entry("BRAZIL", "BRA")
    );

    private static final Map<String, String> KNOWN_FOREIGN_NATIONALITY_OVERRIDES = Map.ofEntries(
            Map.entry("ismail ssenyange", "UGA"),
            Map.entry("ismail ssenadzhi", "UGA"),
            Map.entry("ismail ssenandzhi", "UGA"),
            Map.entry("ismail ssenandji", "UGA"),
            Map.entry("ismail senandzhi", "UGA"),
            Map.entry("ismail sennadzhi", "UGA"),
            Map.entry("filipo trevizani", "ITA"),
            Map.entry("filippo trevisani", "ITA"),
            Map.entry("filippo trevizani", "ITA"),
            Map.entry("filipo trevisani", "ITA"),
            Map.entry("ahmed nasaf", "ITA"),
            Map.entry("ahmed nasef", "ITA"),
            Map.entry("ahmed naseb", "ITA"),
            Map.entry("marija vrajic", "CRO"),
            Map.entry("agnieszka kujach", "POL"),
            Map.entry("siylwia kolecka", "POL"),
            Map.entry("sylwia kolecka", "POL")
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
     * Explicit consent allowlist for the site owner's own profile so U18 results remain visible.
     */
    public static boolean isMinorFilterExemptName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return false;
        }
        String normalized = BulgarianTransliterator.normalizeName(fullName);
        return normalized.equals("martin nedkov")
                || normalized.equals("nedkov martin")
                || (normalized.startsWith("martin ") && normalized.endsWith(" nedkov"));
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

    public static boolean isMinorResult(
            String fullName,
            String distanceLabel,
            String category,
            Integer birthYear,
            int referenceYear
    ) {
        if (isMinorFilterExemptName(fullName)) {
            return false;
        }
        return isMinorResult(distanceLabel, category, birthYear, referenceYear);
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
     * Normalizes an ISO-2/IOC nationality code or country name (e.g. "BG", "BGR", "KE", "Bulgaria")
     * into a 3-letter IOC code ("BUL", "KEN", ...). Returns null for blanks/placeholders.
     */
    public static String normalizeNationality(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = raw.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (cleaned.equals("-") || cleaned.equals("--") || cleaned.equals("N/A") || cleaned.equals("NONE")) {
            return null;
        }
        String mapped = COUNTRY_TO_IOC.get(cleaned);
        if (mapped != null) {
            return mapped;
        }
        if (cleaned.matches("^[A-Z]{3}$")) {
            return cleaned;
        }
        if (cleaned.matches("^[A-Z]{2}$")) {
            return cleaned;
        }
        return null;
    }

    /**
     * Returns an explicit IOC nationality override for verified foreign athletes who registered
     * locally as "BG"/"BUL" or raced in PDFs lacking a nationality column. Returns null otherwise.
     */
    public static String findKnownForeignNationalityOverride(String normalizedName) {
        if (normalizedName == null || normalizedName.isBlank()) {
            return null;
        }
        String cleaned = BulgarianTransliterator.normalizeName(normalizedName);
        String direct = KNOWN_FOREIGN_NATIONALITY_OVERRIDES.get(cleaned);
        if (direct != null) {
            return direct;
        }
        if (cleaned.startsWith("ismail ") && (cleaned.contains("ssen") || cleaned.contains("senand"))) {
            return "UGA";
        }
        return null;
    }

    /**
     * Resolves an athlete's effective IOC nationality code, giving precedence to explicit known
     * foreign overrides even when a timing feed reports "BG"/"BUL" or null.
     */
    public static String resolveNationality(String normalizedName, String rawNationality) {
        String override = findKnownForeignNationalityOverride(normalizedName);
        if (override != null) {
            return override;
        }
        return normalizeNationality(rawNationality);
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
