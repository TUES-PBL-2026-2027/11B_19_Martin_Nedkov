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
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live Bulgarian timing adapter for Tracksport.Live route result pages:
 * https://tracksport.live/r/{eventSlug}/route/{routeSlug}
 */
@Component
public class TracksportLiveFeedProvider implements TimingFeedProvider {

    private static final Pattern COMPETITOR_ROW_SPLIT = Pattern.compile(
            "<div\\s+class=\"results-tr[^\"]*itemprop=\"competitor\"",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern NAME_PATTERN = Pattern.compile(
            "<strong[^>]*itemprop=\"name\"[^>]*>(.*?)</strong>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern BIB_PATTERN = Pattern.compile(
            "<meta\\s+itemprop=\"name\"\\s+content=\"BibNumber\"[^>]*>.*?<span[^>]*itemprop=\"value\"[^>]*>(.*?)</span>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern TIME_PATTERN = Pattern.compile(
            "<meta\\s+itemprop=\"name\"\\s+content=\"OfficialTime\"[^>]*>.*?<(?:b|span)[^>]*itemprop=\"value\"[^>]*>(.*?)</(?:b|span)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern TD_PATTERN = Pattern.compile(
            "<div\\s+class=\"results-td([^\"]*)\">(.*?)</div>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern TIME_CLOCK_PATTERN = Pattern.compile("(\\d{1,2}:\\d{2}(?::\\d{2})?)");

    private final HttpClient httpClient;

    public TracksportLiveFeedProvider() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderKey() {
        return "tracksport-live";
    }

    @Override
    public String getDisplayName() {
        return "Tracksport.Live Official Results";
    }

    @Override
    public String getDescription() {
        return "Pulls official finishers and chip times from Tracksport.Live route result pages (/r/{slug}/route/{route}).";
    }

    @Override
    public boolean requiresSourceUrl() {
        return true;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        String url = context.sourceUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("Tracksport.Live provider requires a route result URL");
        }
        URI uri = URI.create(url.trim());
        if (uri.getHost() == null || !uri.getHost().toLowerCase().endsWith("tracksport.live")) {
            throw new IllegalArgumentException("URL must point to tracksport.live");
        }

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "RunScoreBG-Sync/1.0 (+https://github.com/MNedkov09/runscore-bg)")
                .header("Accept", "text/html")
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Tracksport.Live returned HTTP " + response.statusCode());
            }
            List<ParsedResultRow> rows = parseRouteHtml(response.body());
            return new SyncPayload(
                    rows,
                    List.of(),
                    "Synced " + rows.size() + " official finishers from Tracksport.Live (" + uri.getPath() + ")"
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Tracksport.Live sync interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to fetch Tracksport.Live results: " + ex.getMessage(), ex);
        }
    }

    public List<ParsedResultRow> parseRouteHtml(String html) {
        if (html == null || html.isBlank()) {
            throw new IllegalArgumentException("Empty HTML received from Tracksport.Live");
        }

        int tbodyIdx = html.indexOf("results-tbody");
        String bodySection = tbodyIdx >= 0 ? html.substring(tbodyIdx) : html;
        String[] blocks = bodySection.split("<div\\s+class=\"results-tr\\b");

        List<ParsedResultRow> rows = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();

        for (int i = 1; i < blocks.length; i++) {
            String block = blocks[i];
            if (!block.contains("itemprop=\"competitor\"")) {
                continue;
            }

            String name = cleanText(extractFirst(block, NAME_PATTERN));
            if (name.isBlank()) {
                continue;
            }

            String rawTime = cleanText(extractFirst(block, TIME_PATTERN));
            Matcher timeMatcher = TIME_CLOCK_PATTERN.matcher(rawTime);
            if (!timeMatcher.find()) {
                continue;
            }

            RaceTime finishTime;
            try {
                finishTime = RaceTime.parse(timeMatcher.group(1));
            } catch (IllegalArgumentException ex) {
                continue;
            }

            String normalized = BulgarianTransliterator.normalizeName(name);
            if (normalized.isEmpty() || !seenRunners.add(normalized)) {
                continue;
            }

            String rawBib = cleanText(extractFirst(block, BIB_PATTERN));
            String bib = (!rawBib.isEmpty() && seenBibs.add(rawBib)) ? rawBib : null;

            String club = null;
            String category = null;
            Matcher tdMatcher = TD_PATTERN.matcher(block);
            boolean afterNameCell = false;
            int offsetAfterName = 0;
            while (tdMatcher.find()) {
                String classes = tdMatcher.group(1);
                String cellText = cleanText(tdMatcher.group(2));
                if (classes.contains("name")) {
                    afterNameCell = true;
                    offsetAfterName = 0;
                    continue;
                }
                if (afterNameCell) {
                    offsetAfterName++;
                    if (offsetAfterName == 1 && !cellText.isEmpty() && !"-".equals(cellText)) {
                        club = cellText;
                    } else if (offsetAfterName == 2 && !cellText.isEmpty()) {
                        category = cellText;
                        break;
                    }
                }
            }

            Gender gender = inferGender(category);
            if (category == null || category.isBlank()) {
                category = gender.getDbValue();
            }

            rows.add(new ParsedResultRow(
                    bib,
                    name,
                    gender,
                    null,
                    club,
                    category,
                    ResultStatus.FINISHED,
                    finishTime
            ));
        }

        if (rows.isEmpty()) {
            throw new IllegalStateException("No finished Tracksport.Live competitor rows found on page.");
        }
        return rows;
    }

    private Gender inferGender(String rawCategory) {
        if (rawCategory == null) return Gender.OTHER;
        String lower = rawCategory.toLowerCase();
        if (lower.contains("жени") || lower.contains("women") || lower.contains("female")
                || lower.startsWith("ж") || lower.startsWith("f")) {
            return Gender.F;
        }
        if (lower.contains("мъже") || lower.contains("men") || lower.contains("male")
                || lower.startsWith("м") || lower.startsWith("m")) {
            return Gender.M;
        }
        return Gender.OTHER;
    }

    private String extractFirst(String text, Pattern pattern) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1) : "";
    }

    private String cleanText(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]+>", " ")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&")
                .replace("&nbsp;", " ")
                .replace("&#8211;", "-")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
