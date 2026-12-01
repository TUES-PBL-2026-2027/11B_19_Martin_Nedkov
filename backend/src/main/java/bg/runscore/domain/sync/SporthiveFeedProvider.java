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
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Official public JSON timing adapter for MYLAPS Sporthive / Speedhive
 * ({@code https://eventresults-api.speedhive.com/sporthive/races/{raceId}/participants}),
 * powering Marathon Varna, Marathon Stara Zagora, DZI Marathon Burgas, and other
 * MYLAPS-timed Bulgarian running events (both numeric 2024–2025 IDs and 2026 UUIDs).
 */
@Component
public class SporthiveFeedProvider implements TimingFeedProvider {

    private static final String API_BASE = "https://eventresults-api.speedhive.com/sporthive/races/";
    private static final int MAX_PAGES = 400; // 400 * 10 = 4,000 finishers per distance
    private static final int FETCH_BATCH_SIZE = 6;

    private static final Pattern RACE_ID_PATTERN = Pattern.compile("/races/([A-Za-z0-9\\-]+)");
    private static final Pattern FRACTIONAL_TIME_PATTERN = Pattern.compile("^(\\d{1,2}:\\d{2}:\\d{2})(?:\\.(\\d+))?$");

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public SporthiveFeedProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderKey() {
        return "mylaps-sporthive";
    }

    @Override
    public String getDisplayName() {
        return "MYLAPS Sporthive Official Results";
    }

    @Override
    public String getDescription() {
        return "Imports official chip & gun times from MYLAPS Sporthive public JSON feeds (Varna, Stara Zagora, Burgas Marathons).";
    }

    @Override
    public boolean requiresSourceUrl() {
        return true;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        String url = context.sourceUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("MYLAPS Sporthive provider requires a race API URL");
        }
        String raceId = extractRaceId(url);
        if (raceId == null) {
            throw new IllegalArgumentException("Could not extract MYLAPS Sporthive race ID from URL: " + url);
        }

        List<ParsedResultRow> rows = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();
        RaceTime[] winnerHolder = new RaceTime[1];

        try {
            URI firstUri = URI.create(API_BASE + raceId + "/participants?page=0");
            String firstJson = httpGet(firstUri);
            JsonNode firstRoot = objectMapper.readTree(firstJson);
            rows.addAll(parseParticipantsNode(firstRoot, seenRunners, seenBibs, winnerHolder));

            int totalPages = Math.min(Math.max(firstRoot.path("totalPages").asInt(1), 1), MAX_PAGES);
            boolean isLast = firstRoot.path("last").asBoolean(totalPages <= 1);

            if (!isLast && totalPages > 1) {
                for (int startPage = 1; startPage < totalPages; startPage += FETCH_BATCH_SIZE) {
                    int endPage = Math.min(startPage + FETCH_BATCH_SIZE, totalPages);
                    List<java.util.concurrent.CompletableFuture<String>> batchFutures = new ArrayList<>(endPage - startPage);
                    for (int p = startPage; p < endPage; p++) {
                        URI pageUri = URI.create(API_BASE + raceId + "/participants?page=" + p);
                        batchFutures.add(httpGetAsync(pageUri));
                    }

                    boolean reachedLast = false;
                    for (java.util.concurrent.CompletableFuture<String> future : batchFutures) {
                        String pageJson = future.join();
                        if (pageJson == null || pageJson.isBlank()) {
                            continue;
                        }
                        JsonNode root = objectMapper.readTree(pageJson);
                        rows.addAll(parseParticipantsNode(root, seenRunners, seenBibs, winnerHolder));
                        if (root.path("last").asBoolean(false) || root.path("content").isEmpty()) {
                            reachedLast = true;
                        }
                    }
                    if (reachedLast) {
                        break;
                    }
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("MYLAPS Sporthive sync interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed fetching MYLAPS Sporthive results: " + ex.getMessage(), ex);
        }

        if (rows.isEmpty()) {
            throw new IllegalStateException("No finished running participants found in MYLAPS Sporthive race " + raceId);
        }

        return new SyncPayload(
                rows,
                List.of(),
                "Synced " + rows.size() + " official finishers from MYLAPS Sporthive"
        );
    }

    public List<ParsedResultRow> parseParticipantsPage(String json) throws IOException {
        return parseParticipantsNode(objectMapper.readTree(json), new HashSet<>(), new HashSet<>(), new RaceTime[1]);
    }

    private List<ParsedResultRow> parseParticipantsNode(
            JsonNode root,
            Set<String> seenRunners,
            Set<String> seenBibs,
            RaceTime[] winnerHolder
    ) {
        JsonNode content = root.path("content");
        if (!content.isArray()) {
            return List.of();
        }

        List<ParsedResultRow> rows = new ArrayList<>();
        for (JsonNode item : content) {
            if (item.path("dns").asBoolean(false)
                    || item.path("dsq").asBoolean(false)
                    || item.path("dnf").asBoolean(false)) {
                continue;
            }
            String statusText = item.path("status").asText("").trim().toLowerCase(Locale.ROOT);
            if (!statusText.isEmpty() && (statusText.contains("dnf") || statusText.contains("dns")
                    || statusText.contains("dsq") || statusText.contains("disq") || statusText.equals("dq"))) {
                continue;
            }
            Integer overallRank = null;
            if (item.has("overallPosition") && !item.path("overallPosition").isNull()) {
                int pos = item.path("overallPosition").asInt(0);
                if (pos <= 0) {
                    continue;
                }
                overallRank = pos;
            }

            String rawName = item.path("name").asText("").replaceAll("\\s+", " ").trim();
            String normalized = BulgarianTransliterator.normalizeName(rawName);
            if (rawName.length() < 3 || normalized.isEmpty()) {
                continue;
            }

            RaceTime chipTime = parseSporthiveTime(item.path("chipTimeOfParticipant").asText(""));
            RaceTime gunTime = parseSporthiveTime(item.path("gunTimeOfParticipant").asText(""));
            RaceTime finishTime = ResultSanityValidator.selectReliableFinishTime(
                    gunTime, chipTime, overallRank, winnerHolder[0]
            );
            if (finishTime == null || finishTime.toMillis() <= 0) {
                continue;
            }
            if (winnerHolder[0] == null && (overallRank == null || overallRank == 1)) {
                winnerHolder[0] = finishTime;
            }

            if (!seenRunners.add(normalized)) {
                continue;
            }

            String bib = item.path("bib").asText("").trim();
            String safeBib = (!bib.isEmpty() && seenBibs.add(bib)) ? bib : null;

            String g = item.path("gender").asText("").trim().toUpperCase(Locale.ROOT);
            Gender gender = "M".equals(g) ? Gender.M : ("F".equals(g) || "W".equals(g)) ? Gender.F : Gender.OTHER;

            String category = item.path("raceCategory").asText("").trim();
            if (category.isEmpty()) {
                category = gender.getDbValue();
            }
            String nationality = ResultSanityValidator.normalizeNationality(item.path("country").asText(""));

            rows.add(new ParsedResultRow(
                    safeBib,
                    rawName,
                    gender,
                    null,
                    null,
                    category,
                    ResultStatus.FINISHED,
                    finishTime,
                    null,
                    null,
                    nationality
            ));
        }
        return rows;
    }

    private RaceTime parseSporthiveTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        Matcher m = FRACTIONAL_TIME_PATTERN.matcher(trimmed);
        if (!m.matches()) {
            return null;
        }
        String hms = m.group(1);
        if ("00:00:00".equals(hms)) {
            return null;
        }
        String frac = m.group(2);
        String normalized = (frac != null && !frac.isEmpty())
                ? hms + "." + frac.substring(0, Math.min(3, frac.length()))
                : hms;
        try {
            return RaceTime.parse(normalized);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String extractRaceId(String url) {
        Matcher m = RACE_ID_PATTERN.matcher(url);
        return m.find() ? m.group(1).trim() : null;
    }

    private String httpGet(URI uri) throws IOException, InterruptedException {
        HttpRequest req = buildRequest(uri);
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("MYLAPS Sporthive API returned HTTP " + resp.statusCode());
        }
        return resp.body();
    }

    private java.util.concurrent.CompletableFuture<String> httpGetAsync(URI uri) {
        return httpClient.sendAsync(buildRequest(uri), HttpResponse.BodyHandlers.ofString())
                .thenApply(resp -> (resp.statusCode() >= 200 && resp.statusCode() < 300) ? resp.body() : null)
                .exceptionally(ex -> null);
    }

    private HttpRequest buildRequest(URI uri) {
        return HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(18))
                .header("User-Agent", "RunHub-Sync/1.0 (+https://github.com/MNedkov09/runscore-bg)")
                .header("Accept", "application/json")
                .GET()
                .build();
    }
}
