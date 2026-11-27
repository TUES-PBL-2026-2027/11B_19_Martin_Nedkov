package bg.runscore.domain.discovery;

import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.RaceDistance;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Automatically discovers Bulgarian ultra-trail, skyrunning, and road running events from
 * Race-Tracking.com (https://race-tracking.com — Pirin Ultra, Tryavna Ultra, Balkan Ultra,
 * Belasitsa SkyRun, Black Sea Trail, Nesebar Half Marathon, Kodzha Kaya, Rhodo Rock, etc.).
 */
@Component
public class RaceTrackingDiscoverySource implements RaceDiscoverySource {

    private static final Logger log = LoggerFactory.getLogger(RaceTrackingDiscoverySource.class);

    private static final String INDEX_URL = "https://race-tracking.com/";
    private static final Pattern INDEX_LINK_PATTERN = Pattern.compile(
            "href=\"([A-Za-z0-9_\\-]+/)\"[^>]*>(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern YEAR_PATTERN = Pattern.compile("(20[12]\\d)");
    private static final Pattern RACE_ROW_PATTERN = Pattern.compile(
            "href=\"race\\.php\\?race_id=(\\d+)\"[^>]*>(.*?)</a>(.*?)(?=href=\"race\\.php\\?race_id=|</table>|$)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern KM_PATTERN = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s*(?:km|км|k)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern ELEV_PATTERN = Pattern.compile(
            "(\\d{2,5})\\s*(?:D\\+?|m\\+)",
            Pattern.CASE_INSENSITIVE
    );

    private final HttpClient httpClient;

    public RaceTrackingDiscoverySource() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getSourceKey() {
        return "race-tracking-discovery";
    }

    @Override
    public String getDisplayName() {
        return "Race-Tracking.com (Pirin Ultra, Tryavna Ultra, SkyRuns)";
    }

    @Override
    public List<DiscoveredRace> discoverRaces(int maxEvents) {
        int minYear = LocalDate.now().getYear() - 1;
        return crawlEvents(minYear, Math.min(Math.max(maxEvents, 20), 40));
    }

    @Override
    public List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        int minYear = LocalDate.now().getYear() - Math.min(Math.max(yearsBack, 1), 5);
        int limit = Math.min(Math.max(yearsBack * 35, maxEvents * 4), 140);
        return crawlEvents(minYear, limit);
    }

    private List<DiscoveredRace> crawlEvents(int minYear, int limit) {
        String indexHtml = fetchHtml(INDEX_URL);
        if (indexHtml == null) {
            return List.of();
        }

        List<EventStub> stubs = parseIndexHtml(indexHtml, minYear, limit * 2);
        List<DiscoveredRace> discovered = new ArrayList<>();
        int batchSize = 8;

        for (int i = 0; i < stubs.size() && discovered.size() < limit; i += batchSize) {
            int end = Math.min(i + batchSize, stubs.size());
            List<EventStub> slice = stubs.subList(i, end);
            List<java.util.concurrent.CompletableFuture<String>> futures = slice.stream()
                    .map(s -> fetchHtmlAsync(INDEX_URL + s.folder()))
                    .toList();
            for (int j = 0; j < slice.size() && discovered.size() < limit; j++) {
                EventStub stub = slice.get(j);
                try {
                    String eventHtml = futures.get(j).join();
                    if (eventHtml == null) continue;
                    DiscoveredRace race = parseEventOverview(stub.folder(), stub.title(), stub.year(), eventHtml);
                    if (race != null) {
                        discovered.add(race);
                    }
                } catch (Exception ex) {
                    log.warn("Failed parsing Race-Tracking event {}: {}", stub.folder(), ex.getMessage());
                }
            }
        }
        return discovered;
    }

    public List<EventStub> parseIndexHtml(String html, int minYear, int limit) {
        Map<String, EventStub> unique = new LinkedHashMap<>();
        Matcher m = INDEX_LINK_PATTERN.matcher(html);
        while (m.find() && unique.size() < limit) {
            String folder = m.group(1).trim();
            String rawTitle = m.group(2).replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
            if (rawTitle.isBlank() || folder.equalsIgnoreCase("i/") || folder.equalsIgnoreCase("css/")) {
                continue;
            }
            if (ResultSanityValidator.hasNonRunningSportKeyword(rawTitle)
                    || ResultSanityValidator.hasNonRunningSportKeyword(folder)) {
                continue;
            }
            if (isNonBulgarianEvent(rawTitle, folder)) {
                continue;
            }
            Integer year = extractYear(rawTitle + " " + folder);
            if (year == null || year < minYear) {
                continue;
            }
            unique.putIfAbsent(folder.toLowerCase(Locale.ROOT), new EventStub(folder, rawTitle, year));
        }
        return new ArrayList<>(unique.values());
    }

    public DiscoveredRace parseEventOverview(String folder, String title, int year, String html) {
        String eventBaseUrl = INDEX_URL + folder;
        Map<String, DiscoveredRace.DiscoveredDistance> distancesByLabel = new LinkedHashMap<>();

        Matcher rm = RACE_ROW_PATTERN.matcher(html);
        while (rm.find() && distancesByLabel.size() < 8) {
            String raceId = rm.group(1).trim();
            String routeTitle = clean(rm.group(2));
            String context = clean(rm.group(3));
            String combined = routeTitle + " " + context;

            if (ResultSanityValidator.isNonRunningRoute(routeTitle)) {
                continue;
            }

            boolean isBackyard = ResultSanityValidator.isTimedOrBackyardRace(title + " " + routeTitle + " " + context);
            if (isBackyard) {
                BigDecimal lapKm = parseDistanceKm(combined);
                if (lapKm == null || lapKm.compareTo(new BigDecimal("1.0")) < 0 || lapKm.compareTo(new BigDecimal("25")) > 0) {
                    lapKm = new BigDecimal("6.71");
                }
                int elev = parseElevation(combined, lapKm);
                String label = "Backyard Ultra";
                String feedUrl = eventBaseUrl + "results.php?race_id=" + raceId
                        + "#mode=backyard&lapKm=" + lapKm.stripTrailingZeros().toPlainString();
                distancesByLabel.putIfAbsent(label, new DiscoveredRace.DiscoveredDistance(
                        label, lapKm, elev, "race-tracking", feedUrl, RaceDistance.RANKING_DISTANCE, null
                ));
                continue;
            }

            // Skip kids/mini runs < 2km or unstarted events with 0 finishers
            if (combined.toLowerCase(Locale.ROOT).contains("finished: 0")
                    && !combined.toLowerCase(Locale.ROOT).contains("race finished")) {
                continue;
            }

            BigDecimal km = parseDistanceKm(combined);
            if (km == null || km.compareTo(new BigDecimal("1.5")) < 0) {
                continue;
            }
            int elev = parseElevation(combined, km);
            String label = km.stripTrailingZeros().toPlainString() + " km";
            String feedUrl = eventBaseUrl + "results.php?race_id=" + raceId;

            distancesByLabel.putIfAbsent(label, new DiscoveredRace.DiscoveredDistance(
                    label, km, elev, "race-tracking", feedUrl
            ));
        }

        if (distancesByLabel.isEmpty()) {
            return null;
        }

        String cleanName = title.matches(".*\\b20[12]\\d\\b.*") ? title : (title + " " + year);
        String city = inferCity(cleanName + " " + folder);
        RaceSurface surface = detectSurface(cleanName);
        OffsetDateTime startDate = inferEventDate(cleanName + " " + folder, year);
        RaceStatus status = startDate.toLocalDate().isAfter(LocalDate.now())
                ? RaceStatus.UPCOMING
                : RaceStatus.COMPLETED;

        String slug = BulgarianTransliterator.toSlug("rt-" + folder.replace("/", ""));
        return new DiscoveredRace(
                slug,
                cleanName,
                city,
                city.equals("Sofia") ? "Sofia-grad" : city,
                startDate,
                surface,
                status,
                "Race-Tracking.com",
                eventBaseUrl,
                eventBaseUrl,
                eventBaseUrl,
                new ArrayList<>(distancesByLabel.values())
        );
    }

    private boolean isNonBulgarianEvent(String title, String folder) {
        String lower = (title + " " + folder).toLowerCase(Locale.ROOT);
        return lower.contains("durmitor") || lower.contains("prokletije") || lower.contains("rumija")
                || lower.contains("lovcen") || lower.contains("montenegro") || lower.contains("olympus");
    }

    private Integer extractYear(String text) {
        Matcher m = YEAR_PATTERN.matcher(text);
        Integer found = null;
        while (m.find()) {
            found = Integer.parseInt(m.group(1));
        }
        return found;
    }

    private BigDecimal parseDistanceKm(String text) {
        Matcher m = KM_PATTERN.matcher(text);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(',', '.'));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("half marathon") || lower.contains("полумаратон")) return new BigDecimal("21.10");
        if (lower.contains("marathon") || lower.contains("маратон")) return new BigDecimal("42.20");
        return null;
    }

    private int parseElevation(String text, BigDecimal km) {
        Matcher m = ELEV_PATTERN.matcher(text);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
                // fallback
            }
        }
        return (int) Math.round(km.doubleValue() * 35);
    }

    private RaceSurface detectSurface(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("half marathon") || lower.contains("полумаратон") || lower.contains("nesebar")
                || lower.contains("varnaprime") || lower.contains("12 години")) {
            return RaceSurface.ROAD;
        }
        return RaceSurface.TRAIL;
    }

    private String inferCity(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("pirin") || lower.contains("bansko")) return "Bansko";
        if (lower.contains("tryavna") || lower.contains("трявна")) return "Tryavna";
        if (lower.contains("varna") || lower.contains("black sea") || lower.contains("bst")
                || lower.contains("asparuhovo") || lower.contains("камчийски") || lower.contains("sandrun")) return "Varna";
        if (lower.contains("nesebar") || lower.contains("несебър")) return "Nesebar";
        if (lower.contains("belasitsa") || lower.contains("беласица")) return "Petrich";
        if (lower.contains("kodzha") || lower.contains("коджа")) return "Provadia";
        if (lower.contains("rhodo") || lower.contains("родоп")) return "Kardzhali";
        if (lower.contains("balkanultra") || lower.contains("balkan ultra")) return "Karlovo";
        if (lower.contains("ludogor") || lower.contains("лудогор")) return "Razgrad";
        if (lower.contains("sofia") || lower.contains("софия") || lower.contains("vitosha")) return "Sofia";
        if (lower.contains("burgas") || lower.contains("бургас") || lower.contains("via pontica")) return "Burgas";
        if (lower.contains("plovdiv") || lower.contains("пловдив")) return "Plovdiv";
        return "Bulgaria";
    }

    private OffsetDateTime inferEventDate(String text, int year) {
        String lower = text.toLowerCase(Locale.ROOT);
        int month = 6;
        int day = 15;
        if (lower.contains("pirin")) { month = 9; day = 20; }
        else if (lower.contains("tryavnaultra") || lower.contains("tryavna ultra")) { month = 7; day = 18; }
        else if (lower.contains("tryavna") || lower.contains("трявна")) { month = 10; day = 10; }
        else if (lower.contains("belasitsa")) { month = 10; day = 25; }
        else if (lower.contains("black sea") || lower.contains("bst")) { month = 11; day = 8; }
        else if (lower.contains("nesebar")) { month = 11; day = 15; }
        else if (lower.contains("kodzha")) { month = 4; day = 19; }
        else if (lower.contains("rhodo")) { month = 5; day = 17; }
        else if (lower.contains("balkan ultra")) { month = 8; day = 16; }
        else if (lower.contains("sandrun") || lower.contains("камчийски")) { month = 6; day = 21; }
        else if (lower.contains("sunrise")) { month = 5; day = 3; }
        else if (lower.contains("ludogor")) { month = 7; day = 27; }
        else if (lower.contains("wolf")) { month = 9; day = 6; }
        else if (lower.contains("brutus")) { month = 3; day = 22; }
        LocalDate date = LocalDate.of(year, month, day);
        if (date.isAfter(LocalDate.now())) {
            date = LocalDate.now().minusDays(7);
        }
        return OffsetDateTime.of(date, LocalTime.of(8, 0), ZoneOffset.ofHours(3));
    }

    private String clean(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String fetchHtml(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(14))
                .header("User-Agent", "RunHub-Discovery/1.0")
                .GET()
                .build();
        try {
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return resp.body();
            }
            return null;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException ex) {
            log.warn("Failed fetching Race-Tracking {}: {}", url, ex.getMessage());
            return null;
        }
    }

    private java.util.concurrent.CompletableFuture<String> fetchHtmlAsync(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(14))
                .header("User-Agent", "RunHub-Discovery/1.0")
                .GET()
                .build();
        return httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenApply(resp -> (resp.statusCode() >= 200 && resp.statusCode() < 300) ? resp.body() : null)
                .exceptionally(ex -> null);
    }

    public record EventStub(String folder, String title, int year) {
    }
}
