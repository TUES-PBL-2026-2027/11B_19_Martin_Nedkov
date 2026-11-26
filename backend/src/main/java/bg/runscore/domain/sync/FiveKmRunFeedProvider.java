package bg.runscore.domain.sync;

import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Live Bulgarian timing adapter for 5kmrun.bg (https://app.5kmrun.bg/5kmrun/result/{id}).
 * Parses the structured JSON embedded in each public <tr data-result-row data-values="..."> element.
 */
@Component
public class FiveKmRunFeedProvider implements TimingFeedProvider {

    private static final Pattern DATA_VALUES_PATTERN = Pattern.compile(
            "<tr[^>]*data-result-row[^>]*data-values=\"([^\"]+)\"",
            Pattern.CASE_INSENSITIVE
    );

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public FiveKmRunFeedProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderKey() {
        return "5kmrun";
    }

    @Override
    public String getDisplayName() {
        return "5kmrun.bg Official Results";
    }

    @Override
    public String getDescription() {
        return "Pulls real official results directly from any public https://app.5kmrun.bg/5kmrun/result/{id} event page.";
    }

    @Override
    public boolean requiresSourceUrl() {
        return true;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        String url = context.sourceUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("5kmrun provider requires an app.5kmrun.bg result URL");
        }
        URI uri = URI.create(url.trim());
        if (uri.getHost() == null || !uri.getHost().toLowerCase().endsWith("5kmrun.bg")) {
            throw new IllegalArgumentException(
                    "URL must point to 5kmrun.bg (e.g. https://app.5kmrun.bg/5kmrun/result/3426)"
            );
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
                throw new IllegalStateException("5kmrun.bg returned HTTP " + response.statusCode());
            }
            List<ParsedResultRow> rows = parseEventHtml(response.body());
            return new SyncPayload(
                    rows,
                    List.of(),
                    "Synced " + rows.size() + " official finishers from 5kmrun.bg (" + uri.getPath() + ")"
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("5kmrun.bg sync interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to fetch 5kmrun.bg results: " + ex.getMessage(), ex);
        }
    }

    /**
     * Parses public 5kmrun.bg result table rows into normalized {@link ParsedResultRow} records.
     */
    public List<ParsedResultRow> parseEventHtml(String html) throws IOException {
        if (html == null || html.isBlank()) {
            throw new IllegalArgumentException("Empty HTML received from 5kmrun.bg");
        }

        Matcher matcher = DATA_VALUES_PATTERN.matcher(html);
        List<ParsedResultRow> rows = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();

        while (matcher.find()) {
            String rawJson = unescapeHtmlEntities(matcher.group(1));
            JsonNode node = objectMapper.readTree(rawJson);

            String name = node.path("name").asText("").trim();
            long timeSeconds = node.path("time").asLong(0);
            String rawBarcode = node.hasNonNull("id") ? node.get("id").asText("").trim() : "";
            if (name.isEmpty() || timeSeconds <= 0 || "0".equals(rawBarcode)
                    || ResultSanityValidator.isAnonymousPlaceholderName(name)) {
                continue;
            }

            // Skip anonymous or duplicate entries within the same event
            String normalized = BulgarianTransliterator.normalizeName(name);
            if (normalized.isEmpty() || !seenRunners.add(normalized)) {
                continue;
            }

            String barcodeId = (!rawBarcode.isEmpty() && seenBibs.add(rawBarcode)) ? rawBarcode : null;
            Gender gender = Gender.fromDbValue(node.path("sex").asText(""));
            String ageGroup = node.path("age").asText("").trim();
            String category = ageGroup.isEmpty() ? gender.getDbValue() : gender.getDbValue() + " " + ageGroup;
            RaceTime finishTime = RaceTime.ofMillis(timeSeconds * 1000L);

            rows.add(new ParsedResultRow(
                    barcodeId,
                    name,
                    gender,
                    null,
                    null,
                    category,
                    ResultStatus.FINISHED,
                    finishTime
            ));
        }

        if (rows.isEmpty()) {
            throw new IllegalStateException("No 5kmrun result rows found on page — check the event URL.");
        }
        return rows;
    }

    private String unescapeHtmlEntities(String input) {
        return input
                .replace("&quot;", "\"")
                .replace("&#34;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&");
    }
}
