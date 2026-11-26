package bg.runscore.domain.model;

import bg.runscore.domain.transliteration.BulgarianTransliterator;

import java.util.regex.Pattern;

/**
 * Normalizes individual Bulgarian race edition names into a canonical recurring series
 * (e.g., "Sofia Marathon 2026" -> "Sofia Marathon", "5kmrun Южен Парк №671" -> "5kmrun Южен Парк").
 */
public final class RaceSeriesNormalizer {

    private static final Pattern TRAILING_DATE = Pattern.compile(
            "\\s*(?:\\d{1,2}\\.\\d{1,2}\\.\\d{4}|(?:19|20)\\d{2}-\\d{2}-\\d{2})\\s*$"
    );
    private static final Pattern TRAILING_RUN_NUMBER = Pattern.compile(
            "\\s*(?:бягане\\s*)?(?:№|#)\\s*\\d+\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern TRAILING_YEAR = Pattern.compile(
            "\\s*(?:['’`]\\d{2}|\\b(?:19|20)\\d{2}\\b)\\s*$"
    );
    private static final Pattern TRAILING_EDITION_MARKER = Pattern.compile(
            "\\s*(?:edition\\s*\\d+|издание\\s*\\d+|\\b(?:I|II|III|IV|V|VI|VII|VIII|IX|X)\\b)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern TRAILING_SEPARATORS = Pattern.compile("[\\s\\-–—/|,:]+$");

    private RaceSeriesNormalizer() {
    }

    public record SeriesIdentity(String slug, String name) {
    }

    public static SeriesIdentity deriveSeries(String raceName, String fallbackSlug) {
        String cleaned = raceName == null ? "" : raceName.trim().replaceAll("\\s+", " ");
        // Repeatedly peel off trailing date, run number, year, and Roman/edition markers
        for (int i = 0; i < 4; i++) {
            String previous = cleaned;
            cleaned = TRAILING_DATE.matcher(cleaned).replaceAll("");
            cleaned = TRAILING_RUN_NUMBER.matcher(cleaned).replaceAll("");
            cleaned = TRAILING_YEAR.matcher(cleaned).replaceAll("");
            cleaned = TRAILING_SEPARATORS.matcher(cleaned).replaceAll("").trim();
            if (cleaned.equals(previous)) {
                break;
            }
        }
        // Only strip trailing Roman edition token if something meaningful remains
        String withoutRoman = TRAILING_SEPARATORS.matcher(
                TRAILING_EDITION_MARKER.matcher(cleaned).replaceAll("")
        ).replaceAll("").trim();
        if (withoutRoman.length() >= 4) {
            cleaned = withoutRoman;
        }

        if (cleaned.isBlank()) {
            cleaned = raceName != null && !raceName.isBlank() ? raceName.trim() : "Bulgarian Race";
        }

        String slug = BulgarianTransliterator.toSlug(cleaned);
        if (slug.isBlank()) {
            slug = fallbackSlug != null && !fallbackSlug.isBlank() ? fallbackSlug : "race-series";
        }
        return new SeriesIdentity(slug, cleaned);
    }
}
