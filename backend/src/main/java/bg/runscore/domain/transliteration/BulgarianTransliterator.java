package bg.runscore.domain.transliteration;

import java.util.Map;

/**
 * Official Bulgarian Cyrillic-to-Latin transliteration helper.
 * Ensures runner profiles match across race exports regardless of whether
 * an organizer publishes "Иван Петров" or "Ivan Petrov".
 */
public final class BulgarianTransliterator {

    private static final Map<Character, String> CYRILLIC_TO_LATIN = Map.ofEntries(
            Map.entry('а', "a"), Map.entry('б', "b"), Map.entry('в', "v"),
            Map.entry('г', "g"), Map.entry('д', "d"), Map.entry('е', "e"),
            Map.entry('ж', "zh"), Map.entry('з', "z"), Map.entry('и', "i"),
            Map.entry('й', "y"), Map.entry('к', "k"), Map.entry('л', "l"),
            Map.entry('м', "m"), Map.entry('н', "n"), Map.entry('о', "o"),
            Map.entry('п', "p"), Map.entry('р', "r"), Map.entry('с', "s"),
            Map.entry('т', "t"), Map.entry('у', "u"), Map.entry('ф', "f"),
            Map.entry('х', "h"), Map.entry('ц', "ts"), Map.entry('ч', "ch"),
            Map.entry('ш', "sh"), Map.entry('щ', "sht"), Map.entry('ъ', "a"),
            Map.entry('ь', "y"), Map.entry('ю', "yu"), Map.entry('я', "ya")
    );

    private BulgarianTransliterator() {
    }

    public static String normalizeName(String rawName) {
        if (rawName == null) {
            return "";
        }
        String lower = rawName.trim().toLowerCase();
        StringBuilder out = new StringBuilder(lower.length());
        for (char c : lower.toCharArray()) {
            String mapped = CYRILLIC_TO_LATIN.get(c);
            if (mapped != null) {
                out.append(mapped);
            } else if (Character.isLetterOrDigit(c) || Character.isWhitespace(c)) {
                out.append(c);
            }
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    public static String toSlug(String rawText) {
        String normalized = normalizeName(rawText);
        return normalized.replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }
}
