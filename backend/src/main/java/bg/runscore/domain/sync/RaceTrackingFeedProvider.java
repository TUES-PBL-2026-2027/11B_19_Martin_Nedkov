package bg.runscore.domain.sync;

import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Official timing adapter for Race-Tracking.com (https://race-tracking.com — official live
 * results platform for Pirin Ultra, Tryavna Ultra, Balkan Ultra, Belasitsa SkyRun,
 * Black Sea Trail, Nesebar Half Marathon, Kodzha Kaya Ultra Trail, Rhodo Rock, etc.).
 */
@Component
public class RaceTrackingFeedProvider implements TimingFeedProvider {

    private static final Pattern ROW_PATTERN = Pattern.compile(
            "<tr\\s+class=t4[^>]*>(.*?)</tr>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern TD_PATTERN = Pattern.compile(
            "<td[^>]*>(.*?)</td>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern TIME_PATTERN = Pattern.compile("\\b(\\d{1,2}:\\d{2}:\\d{2})\\b");
    private static final Pattern BIB_PATTERN = Pattern.compile("^\\s*(\\d{1,6})\\b");

    private final HttpClient httpClient;

    public RaceTrackingFeedProvider() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderKey() {
        return "race-tracking";
    }

    @Override
    public String getDisplayName() {
        return "Race-Tracking.com Official Results";
    }

    @Override
    public String getDescription() {
        return "Imports official finishers from race-tracking.com (Pirin Ultra, Tryavna Ultra, Balkan Ultra, Belasitsa SkyRun, Black Sea Trail).";
    }

    @Override
    public boolean requiresSourceUrl() {
        return true;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        String url = context.sourceUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("race-tracking.com provider requires a results.php URL");
        }
        URI uri = URI.create(url.trim());
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!host.endsWith("race-tracking.com")) {
            throw new IllegalArgumentException("URL must point to race-tracking.com");
        }

        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "RunHub-Sync/1.0 (+https://github.com/MNedkov09/runscore-bg)")
                .GET()
                .build();
        try {
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new IllegalStateException("race-tracking.com returned HTTP " + resp.statusCode());
            }
            List<ParsedResultRow> rows = parseResultsHtml(resp.body());
            return new SyncPayload(
                    rows,
                    List.of(),
                    "Synced " + rows.size() + " official finishers from race-tracking.com"
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("race-tracking.com sync interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to fetch race-tracking.com results: " + ex.getMessage(), ex);
        }
    }

    public List<ParsedResultRow> parseResultsHtml(String html) {
        if (html == null || html.isBlank()) {
            throw new IllegalArgumentException("Empty HTML received from race-tracking.com");
        }

        List<ParsedResultRow> rows = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();

        Matcher rowMatcher = ROW_PATTERN.matcher(html);
        while (rowMatcher.find()) {
            String rowHtml = rowMatcher.group(1);
            List<String> rawCells = new ArrayList<>();
            Matcher tdMatcher = TD_PATTERN.matcher(rowHtml);
            while (tdMatcher.find()) {
                rawCells.add(tdMatcher.group(1));
            }
            if (rawCells.size() < 6) {
                continue;
            }

            // Cell 5 contains "<B>02:10:35</B><div class=t1>24.9 km</div><div class=t0>@ Final</div>"
            String statusCell = rawCells.get(5);
            String statusPlain = stripTags(statusCell).toLowerCase(Locale.ROOT);
            if (!statusPlain.contains("@ final") && !statusPlain.contains("finished") && !statusPlain.contains("финал")) {
                continue; // Skip DNS, DNF, DSQ, or still-on-course runners
            }

            Matcher timeMatcher = TIME_PATTERN.matcher(statusPlain);
            if (!timeMatcher.find()) {
                continue;
            }
            RaceTime finishTime;
            try {
                finishTime = RaceTime.parse(timeMatcher.group(1));
            } catch (IllegalArgumentException ex) {
                continue;
            }

            // Cell 2 contains "Kristiyan<br>Ivanov"
            String fullName = stripTags(rawCells.get(2).replaceAll("(?i)<br\\s*/?>", " "));
            String normalized = BulgarianTransliterator.normalizeName(fullName);
            if (fullName.length() < 3 || normalized.isEmpty() || !seenRunners.add(normalized)) {
                continue;
            }

            // Cell 1 contains "2242<br><img ...><div class=t000>BUL</div>"
            String bibText = stripTags(rawCells.get(1).replaceAll("(?i)<br\\s*/?>", " "));
            Matcher bm = BIB_PATTERN.matcher(bibText);
            String bib = bm.find() ? bm.group(1) : null;
            String safeBib = (bib != null && seenBibs.add(bib)) ? bib : null;

            // Cell 3 contains "M<br>1" or "F<br>1"
            String genderText = stripTags(rawCells.get(3).replaceAll("(?i)<br\\s*/?>", " ")).toUpperCase(Locale.ROOT);
            Gender gender = genderText.startsWith("F") || genderText.startsWith("W") || genderText.startsWith("Ж")
                    ? Gender.F
                    : genderText.startsWith("M") || genderText.startsWith("М")
                        ? Gender.M
                        : Gender.OTHER;

            // Cell 4 occasionally holds category/club
            String extra = stripTags(rawCells.get(4));
            String category = !extra.isBlank() && extra.length() <= 32 ? extra : gender.getDbValue();

            rows.add(new ParsedResultRow(
                    safeBib,
                    fullName,
                    gender,
                    null,
                    null,
                    category,
                    ResultStatus.FINISHED,
                    finishTime
            ));
        }

        if (rows.isEmpty()) {
            throw new IllegalStateException("No finished runner rows found in race-tracking.com HTML.");
        }
        return rows;
    }

    private String stripTags(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&#39;", "'")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
