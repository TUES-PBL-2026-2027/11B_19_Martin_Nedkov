package bg.runscore.domain.sync;

import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live Bulgarian timing adapter for RunBG Trail Series official result pages:
 * https://trailseries.bg/{event-slug}-results/[#dist={km}]
 */
@Component
public class TrailSeriesFeedProvider implements TimingFeedProvider {

    private static final Pattern TR_OR_HEADING_PATTERN = Pattern.compile(
            "<tr[^>]*>(.*?)</tr>|<h[2-5][^>]*>(.*?)</h[2-5]>|<p[^>]*>\\s*<strong[^>]*>(.*?)</strong>\\s*</p>|<summary[^>]*>(.*?)</summary>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern CELL_PATTERN = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern SECTION_DIST_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:KM|КМ)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TIME_PATTERN = Pattern.compile("^\\d{1,2}:\\d{2}(?::\\d{2})?$");
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d{1,5}$");
    private static final Pattern NON_FINISHER_CELL = Pattern.compile("^(?:DNF|DNS|DSQ|DQ|OVT|OOT)$", Pattern.CASE_INSENSITIVE);

    private final HttpClient httpClient;

    public TrailSeriesFeedProvider() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderKey() {
        return "trailseries-bg";
    }

    @Override
    public String getDisplayName() {
        return "RunBG Trail Series Official Results";
    }

    @Override
    public String getDescription() {
        return "Imports official finisher tables from https://trailseries.bg/{event}-results/ pages.";
    }

    @Override
    public boolean requiresSourceUrl() {
        return true;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        String url = context.sourceUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("RunBG Trail Series provider requires a trailseries.bg results URL");
        }
        URI uri = URI.create(url.trim());
        if (uri.getHost() == null || !uri.getHost().toLowerCase().endsWith("trailseries.bg")) {
            throw new IllegalArgumentException("URL must point to trailseries.bg");
        }

        BigDecimal filterDistKm = parseDistanceFragment(uri.getFragment());
        URI fetchUri = URI.create(uri.getScheme() + "://" + uri.getAuthority() + uri.getRawPath());

        HttpRequest request = HttpRequest.newBuilder(fetchUri)
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "RunScoreBG-Sync/1.0 (+https://github.com/MNedkov09/runscore-bg)")
                .header("Accept", "text/html")
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("trailseries.bg returned HTTP " + response.statusCode());
            }
            List<ParsedResultRow> rows = parseResultsHtml(response.body(), filterDistKm);
            return new SyncPayload(
                    rows,
                    List.of(),
                    "Synced " + rows.size() + " official finishers from trailseries.bg (" + uri.getPath() + ")"
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("trailseries.bg sync interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to fetch trailseries.bg results: " + ex.getMessage(), ex);
        }
    }

    public List<ParsedResultRow> parseResultsHtml(String html, BigDecimal filterDistanceKm) {
        if (html == null || html.isBlank()) {
            throw new IllegalArgumentException("Empty HTML received from trailseries.bg");
        }

        List<ParsedResultRow> rows = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();

        BigDecimal currentDistanceKm = null;
        Gender currentGender = Gender.OTHER;
        int headerTimeIdx = -1;
        int headerPaceOffsetFromEnd = -1;

        Matcher matcher = TR_OR_HEADING_PATTERN.matcher(html);
        while (matcher.find()) {
            String trInner = matcher.group(1);
            String headingInner = matcher.group(2) != null ? matcher.group(2)
                    : (matcher.group(3) != null ? matcher.group(3) : matcher.group(4));
            if (headingInner != null) {
                String headingText = headingInner.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ").replaceAll("\\s+", " ").trim();
                String upperHeading = headingText.toUpperCase();
                Matcher hm = SECTION_DIST_PATTERN.matcher(headingText);
                if (hm.find() && (upperHeading.contains("МЪЖЕ") || upperHeading.contains("ЖЕНИ")
                        || upperHeading.contains("MEN") || upperHeading.contains("WOMEN"))) {
                    currentDistanceKm = new BigDecimal(hm.group(1).replace(',', '.'));
                    currentGender = inferGender(upperHeading);
                    headerTimeIdx = -1;
                    headerPaceOffsetFromEnd = -1;
                }
                continue;
            }

            List<String> cells = extractCells(trInner);
            if (cells.isEmpty()) continue;

            String joined = String.join(" ", cells);
            Matcher distMatcher = SECTION_DIST_PATTERN.matcher(joined);
            String upper = joined.toUpperCase();
            boolean isSectionHeader = distMatcher.find() && (
                    upper.contains("МЪЖЕ") || upper.contains("ЖЕНИ")
                    || upper.contains("MEN") || upper.contains("WOMEN")
                    || upper.contains("FIRST NAME") || upper.contains("ИМЕ")
            );
            if (isSectionHeader) {
                currentDistanceKm = new BigDecimal(distMatcher.group(1).replace(',', '.'));
                currentGender = inferGender(upper);
                headerTimeIdx = -1;
                headerPaceOffsetFromEnd = -1;
                continue;
            }

            // Detect table header row ("Място | Бегач | № | Време | Изоставане | мин/км")
            if (isTableHeaderRow(cells)) {
                headerTimeIdx = findHeaderColumnIndex(cells, "време", "time", "финал", "finish", "резултат");
                int paceIdx = findHeaderColumnIndex(cells, "мин/км", "min/km", "pace", "темпо");
                headerPaceOffsetFromEnd = paceIdx >= 0 ? (cells.size() - paceIdx) : -1;
                continue;
            }

            if (filterDistanceKm != null) {
                if (currentDistanceKm == null
                        || currentDistanceKm.subtract(filterDistanceKm).abs().compareTo(new BigDecimal("0.6")) > 0) {
                    continue;
                }
            }

            // Skip DNF / DNS / DSQ rows (trailseries puts "DNF" in rank or finish column while keeping intermediate LAP split!)
            boolean isNonFinisher = false;
            for (String cell : cells) {
                if (NON_FINISHER_CELL.matcher(cell.trim()).matches()) {
                    isNonFinisher = true;
                    break;
                }
            }
            if (isNonFinisher) {
                continue;
            }

            // If the last non-empty cell is a dash ("-" / "–") after an earlier split time, runner did not cross Finish
            int lastNonEmptyIdx = cells.size() - 1;
            while (lastNonEmptyIdx >= 0 && cells.get(lastNonEmptyIdx).isEmpty()) {
                lastNonEmptyIdx--;
            }
            if (lastNonEmptyIdx >= 0 && (cells.get(lastNonEmptyIdx).equals("-") || cells.get(lastNonEmptyIdx).equals("–"))) {
                continue;
            }

            int resolvedPaceIdx = headerPaceOffsetFromEnd > 0 ? (cells.size() - headerPaceOffsetFromEnd) : -1;
            int timeIdx = -1;
            if (headerTimeIdx >= 0 && headerTimeIdx < cells.size()
                    && headerTimeIdx != resolvedPaceIdx
                    && TIME_PATTERN.matcher(cells.get(headerTimeIdx)).matches()) {
                timeIdx = headerTimeIdx;
            }
            if (timeIdx < 0) {
                for (int i = cells.size() - 1; i >= 0; i--) {
                    if (i == resolvedPaceIdx) {
                        continue;
                    }
                    if (TIME_PATTERN.matcher(cells.get(i)).matches()) {
                        timeIdx = i;
                        break;
                    }
                }
            }
            if (timeIdx < 2) {
                continue;
            }

            RaceTime finishTime;
            try {
                finishTime = RaceTime.parse(cells.get(timeIdx));
            } catch (IllegalArgumentException ex) {
                continue;
            }

            int startIdx = DIGITS_ONLY.matcher(cells.get(0)).matches() ? 1 : 0;
            String bib = null;
            int contentEndIdx = timeIdx;
            if (timeIdx - 1 > startIdx && DIGITS_ONLY.matcher(cells.get(timeIdx - 1)).matches()) {
                bib = cells.get(timeIdx - 1);
                contentEndIdx = timeIdx - 1;
            }

            List<String> nameAndTeam = new ArrayList<>();
            for (int i = startIdx; i < contentEndIdx; i++) {
                nameAndTeam.add(cells.get(i));
            }

            String fullName;
            String club = null;
            if (nameAndTeam.size() >= 3) {
                String firstCell = nameAndTeam.get(0).trim();
                String secondCell = nameAndTeam.get(1).trim();
                if (firstCell.contains(" ")) {
                    fullName = firstCell;
                    if (!secondCell.isEmpty() && !"-".equals(secondCell)) {
                        club = secondCell;
                    }
                } else {
                    fullName = (firstCell + " " + secondCell).trim();
                    String maybeClub = nameAndTeam.get(2).trim();
                    if (!maybeClub.isEmpty() && !"-".equals(maybeClub)) {
                        club = maybeClub;
                    }
                }
            } else if (nameAndTeam.size() == 2) {
                String firstCell = nameAndTeam.get(0).trim();
                String secondCell = nameAndTeam.get(1).trim();
                if (firstCell.contains(" ")) {
                    fullName = firstCell;
                    if (!secondCell.isEmpty() && !"-".equals(secondCell)) {
                        club = secondCell;
                    }
                } else {
                    fullName = (firstCell + " " + secondCell).trim();
                }
            } else if (nameAndTeam.size() == 1) {
                fullName = nameAndTeam.get(0).trim();
            } else {
                continue;
            }

            if (fullName.isBlank()) continue;
            String normalized = BulgarianTransliterator.normalizeName(fullName);
            if (normalized.isEmpty() || !seenRunners.add(normalized)) {
                continue;
            }

            String safeBib = (bib != null && !bib.isEmpty() && seenBibs.add(bib)) ? bib : null;
            String category = currentDistanceKm != null
                    ? currentGender.getDbValue() + " " + currentDistanceKm.stripTrailingZeros().toPlainString() + "K"
                    : currentGender.getDbValue();

            rows.add(new ParsedResultRow(
                    safeBib,
                    fullName,
                    currentGender,
                    null,
                    club,
                    category,
                    ResultStatus.FINISHED,
                    finishTime
            ));
        }

        if (rows.isEmpty()) {
            throw new IllegalStateException("No finisher rows parsed from trailseries.bg table.");
        }
        return rows;
    }

    private BigDecimal parseDistanceFragment(String fragment) {
        if (fragment == null || fragment.isBlank()) return null;
        if (fragment.startsWith("dist=")) {
            try {
                return new BigDecimal(fragment.substring(5).trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private boolean isTableHeaderRow(List<String> cells) {
        int hits = 0;
        for (String c : cells) {
            String lower = c.toLowerCase();
            if (lower.equals("място") || lower.equals("бегач") || lower.equals("време")
                    || lower.equals("мин/км") || lower.equals("изоставане")
                    || lower.equals("time") || lower.equals("min/km") || lower.equals("pace")
                    || lower.equals("rank") || lower.equals("name")) {
                hits++;
            }
        }
        return hits >= 2;
    }

    private int findHeaderColumnIndex(List<String> cells, String... needles) {
        for (String needle : needles) {
            for (int i = 0; i < cells.size(); i++) {
                if (cells.get(i).toLowerCase().contains(needle)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private Gender inferGender(String upper) {
        if (upper.contains("ЖЕНИ") || upper.contains("WOMEN")) return Gender.F;
        if (upper.contains("МЪЖЕ") || upper.contains("MEN")) return Gender.M;
        return Gender.OTHER;
    }

    private List<String> extractCells(String trInnerHtml) {
        List<String> cells = new ArrayList<>();
        Matcher m = CELL_PATTERN.matcher(trInnerHtml);
        while (m.find()) {
            cells.add(cleanText(m.group(1)));
        }
        return cells;
    }

    private String cleanText(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]+>", " ")
                .replace("&quot;", "\"")
                .replace("&#8211;", "-")
                .replace("&#8212;", "-")
                .replace("&#8217;", "'")
                .replace("&#39;", "'")
                .replace("&amp;", "&")
                .replace("&nbsp;", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
