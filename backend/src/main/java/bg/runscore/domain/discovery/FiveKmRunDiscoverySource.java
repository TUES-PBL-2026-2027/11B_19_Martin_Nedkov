package bg.runscore.domain.discovery;

import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Automatically discovers real Bulgarian races from both 5kmrun (Sofia South Park,
 * West Park, Plovdiv, Varna, Burgas, Pleven) and XLkmrun (trail/cross-country events).
 */
@Component
public class FiveKmRunDiscoverySource implements RaceDiscoverySource {

    private static final Logger log = LoggerFactory.getLogger(FiveKmRunDiscoverySource.class);

    private static final String FIVE_KM_INDEX_URL = "https://app.5kmrun.bg/5kmrun/results";
    private static final String XL_INDEX_URL = "https://app.5kmrun.bg/xlrun/results";

    private static final Pattern FIVE_KM_LINK = Pattern.compile("https://app\\.5kmrun\\.bg/5kmrun/result/(\\d+)");
    private static final Pattern XL_LINK = Pattern.compile("https://app\\.5kmrun\\.bg/xlrun/result/(\\d+)");
    private static final Pattern TITLE_PATTERN = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DATE_PATTERN = Pattern.compile("(\\d{2}\\.\\d{2}\\.\\d{4})");
    private static final Pattern DISTANCE_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*км", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter BG_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final HttpClient httpClient;

    public FiveKmRunDiscoverySource() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getSourceKey() {
        return "5kmrun-discovery";
    }

    @Override
    public String getDisplayName() {
        return "5kmrun.bg & XLkmrun (All Bulgarian Cities)";
    }

    @Override
    public List<DiscoveredRace> discoverRaces(int maxEvents) {
        List<DiscoveredRace> discovered = new ArrayList<>();
        // Pull ~8-10 months across all 6 Bulgarian cities (up to 240 events across 5 paginated index pages)
        int fiveKmLimit = Math.min(Math.max(120, maxEvents * 6), 240);
        int xlLimit = Math.max(12, Math.min(25, maxEvents));

        discovered.addAll(discoverFiveKmEvents(fiveKmLimit));
        discovered.addAll(discoverXlEvents(xlLimit));
        return discovered;
    }

    @Override
    public List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        // Pull ~1.5-2 years of 5kmrun across Bulgaria + XLkmrun archive (leaving plenty of Neon free-tier space for major marathons/trails)
        List<DiscoveredRace> discovered = new ArrayList<>();
        int fiveKmLimit = Math.min(Math.max(yearsBack * 80, maxEvents * 6), 320);
        discovered.addAll(discoverFiveKmEvents(fiveKmLimit));
        discovered.addAll(discoverXlEvents(Math.min(Math.max(yearsBack * 20, maxEvents), 75)));
        return discovered;
    }

    private List<DiscoveredRace> discoverFiveKmEvents(int limit) {
        List<DiscoveredRace> results = new ArrayList<>();
        Set<String> urls = new LinkedHashSet<>();

        int pagesNeeded = (int) Math.ceil(limit / 50.0);
        for (int page = 0; page < pagesNeeded && urls.size() < limit; page++) {
            String indexUrl = page == 0 ? FIVE_KM_INDEX_URL : (FIVE_KM_INDEX_URL + "/0/" + (page * 50));
            String indexHtml = fetchHtml(indexUrl);
            if (indexHtml == null) break;
            Set<String> pageUrls = extractUniqueUrls(indexHtml, FIVE_KM_LINK, limit - urls.size());
            if (pageUrls.isEmpty()) break;
            urls.addAll(pageUrls);
        }

        List<String> urlList = new ArrayList<>(urls);
        int batchSize = 8;
        for (int i = 0; i < urlList.size(); i += batchSize) {
            int end = Math.min(i + batchSize, urlList.size());
            List<String> slice = urlList.subList(i, end);
            List<java.util.concurrent.CompletableFuture<String>> futures = slice.stream()
                    .map(this::fetchHtmlAsync)
                    .toList();
            for (int j = 0; j < slice.size(); j++) {
                String html = futures.get(j).join();
                if (html == null) continue;
                DiscoveredRace race = parseFiveKmTitle(slice.get(j), extractTitle(html));
                if (race != null) {
                    results.add(race);
                }
            }
        }
        return results;
    }

    private List<DiscoveredRace> discoverXlEvents(int limit) {
        String indexHtml = fetchHtml(XL_INDEX_URL);
        if (indexHtml == null) {
            return List.of();
        }

        // XLkmrun publishes separate URLs per distance (5km, 10km, 15km) for the same event.
        // Group them by (location + date) into one multi-distance TrailRace!
        Map<String, XlEventBuilder> grouped = new LinkedHashMap<>();
        List<String> urlList = new ArrayList<>(extractUniqueUrls(indexHtml, XL_LINK, limit));
        int batchSize = 8;
        for (int i = 0; i < urlList.size(); i += batchSize) {
            int end = Math.min(i + batchSize, urlList.size());
            List<String> slice = urlList.subList(i, end);
            List<java.util.concurrent.CompletableFuture<String>> futures = slice.stream()
                    .map(this::fetchHtmlAsync)
                    .toList();
            for (int j = 0; j < slice.size(); j++) {
                String url = slice.get(j);
                String html = futures.get(j).join();
                if (html == null) continue;
                String title = extractTitle(html);
                if (title.isBlank()) continue;

                // Example: "Резултати — XLkmrun — Бонсови Поляни – Люлин планина — 10 км — 22.11.2026 — 5kmrun"
                String[] parts = title.split("\\s*—\\s*");
                if (parts.length < 5) continue;

                String location = parts[2].trim();
                BigDecimal km = parseDistanceKm(parts[3]);
                OffsetDateTime startDate = parseBgDate(title);
                if (km == null || startDate == null) continue;

                String groupKey = BulgarianTransliterator.toSlug("xlkmrun-" + location + "-" + startDate.toLocalDate());
                XlEventBuilder builder = grouped.computeIfAbsent(groupKey, k -> new XlEventBuilder(
                        groupKey,
                        "XLkmrun " + location,
                        extractCity(location),
                        startDate,
                        url
                ));
                String distLabel = km.stripTrailingZeros().toPlainString() + " km";
                int estimatedElev = (int) Math.round(km.doubleValue() * 32); // mountain/cross-country estimate
                builder.distances.add(new DiscoveredRace.DiscoveredDistance(
                        distLabel, km, estimatedElev, "5kmrun", url
                ));
            }
        }

        return grouped.values().stream().map(XlEventBuilder::build).toList();
    }

    public DiscoveredRace parseFiveKmTitle(String url, String title) {
        if (title == null || title.isBlank()) {
            return null;
        }
        // Example: "Резултати — 5 км — Южен Парк — 21.11.2026 — бягане №671 — 5kmrun"
        String[] parts = title.split("\\s*—\\s*");
        if (parts.length < 4) {
            return null;
        }
        String location = parts[2].trim();
        OffsetDateTime startDate = parseBgDate(title);
        if (startDate == null) {
            return null;
        }
        String runNumber = "";
        for (String p : parts) {
            if (p.contains("№")) {
                runNumber = p.substring(p.indexOf('№')).trim();
                break;
            }
        }

        String name = runNumber.isEmpty()
                ? "5kmrun " + location
                : "5kmrun " + location + " " + runNumber;
        String city = extractCity(location);
        String slug = BulgarianTransliterator.toSlug(name + "-" + startDate.toLocalDate());

        return new DiscoveredRace(
                slug,
                name,
                city,
                city.equals("Sofia") ? "Sofia-grad" : city,
                startDate,
                RaceSurface.ROAD,
                RaceStatus.COMPLETED,
                "5kmrun Bulgaria",
                "https://5kmrun.bg",
                "https://app.5kmrun.bg/5kmrun",
                url,
                List.of(new DiscoveredRace.DiscoveredDistance("5 km", new BigDecimal("5.00"), 35, "5kmrun", url))
        );
    }

    private Set<String> extractUniqueUrls(String html, Pattern pattern, int limit) {
        Set<String> urls = new LinkedHashSet<>();
        Matcher matcher = pattern.matcher(html);
        while (matcher.find() && urls.size() < limit) {
            urls.add(matcher.group(0));
        }
        return urls;
    }

    private String extractTitle(String html) {
        Matcher m = TITLE_PATTERN.matcher(html);
        return m.find() ? m.group(1).replaceAll("\\s+", " ").trim() : "";
    }

    private OffsetDateTime parseBgDate(String text) {
        Matcher m = DATE_PATTERN.matcher(text);
        if (!m.find()) return null;
        LocalDate date = LocalDate.parse(m.group(1), BG_DATE);
        return OffsetDateTime.of(date, LocalTime.of(9, 0), ZoneOffset.ofHours(2));
    }

    private BigDecimal parseDistanceKm(String text) {
        Matcher m = DISTANCE_PATTERN.matcher(text);
        if (!m.find()) return null;
        return new BigDecimal(m.group(1).replace(',', '.'));
    }

    private String extractCity(String location) {
        String lower = location.toLowerCase();
        if (lower.contains("пловдив") || lower.contains("гребен канал")) return "Plovdiv";
        if (lower.contains("варна")) return "Varna";
        if (lower.contains("бургас")) return "Burgas";
        if (lower.contains("плевен") || lower.contains("кайлъка")) return "Pleven";
        if (lower.contains("южен парк") || lower.contains("западен парк") || lower.contains("северен парк")
                || lower.contains("бонсови") || lower.contains("люлин") || lower.contains("кремиковци")
                || lower.contains("витоша") || lower.contains("софия")) {
            return "Sofia";
        }
        int openParen = location.indexOf('(');
        int closeParen = location.indexOf(')');
        if (openParen >= 0 && closeParen > openParen) {
            return location.substring(openParen + 1, closeParen).trim();
        }
        return location;
    }

    private String fetchHtml(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", "RunScoreBG-Discovery/1.0")
                .GET()
                .build();
        try {
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return resp.body();
            }
            log.warn("Non-200 status {} while discovering {}", resp.statusCode(), url);
            return null;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException ex) {
            log.warn("Failed fetching {}: {}", url, ex.getMessage());
            return null;
        }
    }

    private java.util.concurrent.CompletableFuture<String> fetchHtmlAsync(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", "RunScoreBG-Discovery/1.0")
                .GET()
                .build();
        return httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenApply(resp -> (resp.statusCode() >= 200 && resp.statusCode() < 300) ? resp.body() : null)
                .exceptionally(ex -> null);
    }

    private static final class XlEventBuilder {
        final String slug;
        final String name;
        final String city;
        final OffsetDateTime startDate;
        final String mainUrl;
        final List<DiscoveredRace.DiscoveredDistance> distances = new ArrayList<>();

        XlEventBuilder(String slug, String name, String city, OffsetDateTime startDate, String mainUrl) {
            this.slug = slug;
            this.name = name;
            this.city = city;
            this.startDate = startDate;
            this.mainUrl = mainUrl;
        }

        DiscoveredRace build() {
            return new DiscoveredRace(
                    slug,
                    name,
                    city,
                    city.equals("Sofia") ? "Sofia-grad" : city,
                    startDate,
                    RaceSurface.TRAIL,
                    RaceStatus.COMPLETED,
                    "5kmrun Bulgaria (XLkmrun)",
                    "https://app.5kmrun.bg/xlrun",
                    "https://app.5kmrun.bg/xlrun",
                    mainUrl,
                    List.copyOf(distances)
            );
        }
    }
}
