package bg.runscore.domain.discovery;

import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Discovers Bulgarian road, trail, and cross-country races from Race Timing BG
 * (https://racetimingbg.com — official timer for Run Bulgaria, Balkan & National Cross Country,
 * Morning Run Sofia, Emine Ultra, Business Run, and 400+ events) and wires each race's
 * embedded my.raceresult.com contest feeds directly for official results import.
 */
@Component
public class RaceTimingBgDiscoverySource implements RaceDiscoverySource {

    private static final Logger log = LoggerFactory.getLogger(RaceTimingBgDiscoverySource.class);

    private static final String RESULTS_INDEX_URL = "https://racetimingbg.com/%d1%80%d0%b5%d0%b7%d1%83%d0%bb%d1%82%d0%b0%d1%82%d0%b8/";
    private static final String UPCOMING_INDEX_URL = "https://racetimingbg.com/%d1%81%d1%8a%d0%b1%d0%b8%d1%82%d0%b8%d1%8f/";

    private static final Pattern EVENT_LINK_PATTERN = Pattern.compile(
            "href=\"(https://racetimingbg\\.com/event/[^\"]+)\"",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern RRPUBLISH_ID_PATTERN = Pattern.compile(
            "new\\s+RRPublish\\s*\\([^,]+,\\s*(\\d{4,8})\\s*,",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TITLE_PATTERN = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern BG_DATE_PATTERN = Pattern.compile("(\\d{1,2}\\.\\d{1,2}\\.(?:19|20)\\d{2})");
    private static final Pattern URL_DATE_PATTERN = Pattern.compile("(\\d{1,2})-(\\d{1,2})-((?:19|20)\\d{2})");
    private static final Pattern KM_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:km|км|k|к)(?![a-zа-я0-9])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern M_PATTERN = Pattern.compile("(?<![a-zа-я0-9])(\\d{3,4})\\s*(?:m|м)(?![a-zа-я0-9])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final DateTimeFormatter BG_DATE = DateTimeFormatter.ofPattern("d.M.yyyy");

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public RaceTimingBgDiscoverySource(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getSourceKey() {
        return "racetimingbg-discovery";
    }

    @Override
    public String getDisplayName() {
        return "Race Timing BG / Run Bulgaria (racetimingbg.com)";
    }

    @Override
    public List<DiscoveredRace> discoverRaces(int maxEvents) {
        return crawlEvents(LocalDate.now().getYear() - 1, Math.min(Math.max(maxEvents, 20), 45), true);
    }

    @Override
    public List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        int minYear = LocalDate.now().getYear() - Math.min(Math.max(yearsBack, 1), 5);
        int limit = Math.min(Math.max(yearsBack * 75, maxEvents * 5), 260);
        return crawlEvents(minYear, limit, false);
    }

    private List<DiscoveredRace> crawlEvents(int minYear, int limit, boolean includeUpcoming) {
        Set<String> urls = new LinkedHashSet<>();

        if (includeUpcoming) {
            String upcomingHtml = fetch(UPCOMING_INDEX_URL);
            if (upcomingHtml != null) {
                extractEventUrls(upcomingHtml, urls, limit);
            }
        }

        String resultsHtml = fetch(RESULTS_INDEX_URL);
        if (resultsHtml != null) {
            extractEventUrls(resultsHtml, urls, limit * 2);
        }

        List<String> urlList = new ArrayList<>(urls);
        List<DiscoveredRace> races = new ArrayList<>();
        int consecutiveTooOld = 0;
        int batchSize = 8;

        for (int i = 0; i < urlList.size() && races.size() < limit && consecutiveTooOld < 12; i += batchSize) {
            int end = Math.min(i + batchSize, urlList.size());
            List<String> slice = urlList.subList(i, end);
            List<java.util.concurrent.CompletableFuture<String>> futures = slice.stream()
                    .map(this::fetchAsync)
                    .toList();

            for (int j = 0; j < slice.size() && races.size() < limit; j++) {
                String eventUrl = slice.get(j);
                try {
                    String html = futures.get(j).join();
                    if (html == null) continue;
                    DiscoveredRace parsed = parseEventPage(eventUrl, html, true, minYear);
                    if (parsed == null) {
                        OffsetDateTime dt = extractDate(cleanTitle(extractFirst(html, TITLE_PATTERN)), eventUrl);
                        if (dt != null && dt.getYear() < minYear) {
                            consecutiveTooOld++;
                        }
                        continue;
                    }
                    consecutiveTooOld = 0;
                    races.add(parsed);
                } catch (Exception ex) {
                    log.warn("Failed parsing RaceTimingBG event {}: {}", eventUrl, ex.getMessage());
                }
            }
        }
        return races;
    }

    public DiscoveredRace parseEventPage(String eventUrl, String html) {
        return parseEventPage(eventUrl, html, true, 0);
    }

    public DiscoveredRace parseEventPage(String eventUrl, String html, boolean fetchContests) {
        return parseEventPage(eventUrl, html, fetchContests, 0);
    }

    public DiscoveredRace parseEventPage(String eventUrl, String html, boolean fetchContests, int minYear) {
        String rawTitle = extractFirst(html, TITLE_PATTERN);
        String cleanedTitle = cleanTitle(rawTitle);
        if (cleanedTitle.isBlank() || ResultSanityValidator.hasNonRunningSportKeyword(cleanedTitle)) {
            return null;
        }

        OffsetDateTime startDate = extractDate(cleanedTitle, eventUrl);
        if (startDate == null || (minYear > 0 && startDate.getYear() < minYear)) {
            return null;
        }

        String displayName = cleanedTitle
                .replaceAll("\\s*[-–—]\\s*\\d{1,2}(?:\\s*[-–—]\\s*\\d{1,2})?\\.\\d{1,2}\\.\\d{4}\\s*$", "")
                .trim();
        if (displayName.isBlank()) {
            displayName = cleanedTitle;
        }
        if (!displayName.matches(".*\\b(19|20)\\d{2}\\b.*")) {
            displayName = displayName + " " + startDate.getYear();
        }

        RaceSurface surface = detectSurface(displayName);
        RaceStatus status = startDate.toLocalDate().isAfter(LocalDate.now())
                ? RaceStatus.UPCOMING
                : RaceStatus.COMPLETED;
        String city = inferCity(displayName);

        String rrEventId = extractFirst(html, RRPUBLISH_ID_PATTERN);
        List<DiscoveredRace.DiscoveredDistance> distances = (fetchContests && !rrEventId.isEmpty())
                ? fetchRaceResultContests(rrEventId, displayName, surface)
                : List.of();
        if (status != RaceStatus.COMPLETED && !distances.isEmpty()) {
            distances = distances.stream()
                    .map(d -> new DiscoveredRace.DiscoveredDistance(
                            d.label(), d.distanceKm(), d.elevationGainM(), null, null, d.rankingMode(), d.durationMinutes()
                    ))
                    .toList();
        }

        if (distances.isEmpty()) {
            BigDecimal guessedKm = parseDistanceKm(displayName);
            BigDecimal km = guessedKm != null ? guessedKm : inferFallbackDistanceKm(displayName, surface);
            String label = guessedKm != null
                    ? km.stripTrailingZeros().toPlainString() + " km"
                    : "Main Course";
            String feedKey = (!rrEventId.isEmpty() && status == RaceStatus.COMPLETED) ? "my-raceresult" : null;
            String feedUrl = feedKey != null ? "https://my.raceresult.com/" + rrEventId + "/results" : null;
            distances = List.of(new DiscoveredRace.DiscoveredDistance(
                    label, km, estimateElevation(km, surface), feedKey, feedUrl
            ));
        }

        String slug = BulgarianTransliterator.toSlug("rtbg-" + displayName);
        return new DiscoveredRace(
                slug,
                displayName,
                city,
                city.equals("Sofia") ? "Sofia-grad" : city,
                startDate,
                surface,
                status,
                "Race Timing BG",
                eventUrl,
                eventUrl,
                !rrEventId.isEmpty() ? "https://my.raceresult.com/" + rrEventId + "/results" : eventUrl,
                distances
        );
    }

    private List<DiscoveredRace.DiscoveredDistance> fetchRaceResultContests(
            String eventId,
            String eventName,
            RaceSurface surface
    ) {
        String configJson = fetch("https://my.raceresult.com/" + eventId + "/results/config?lang=en");
        if (configJson == null || configJson.isBlank()) {
            return List.of();
        }
        try {
            return parseRaceResultContests(eventId, eventName, surface, configJson);
        } catch (Exception ex) {
            log.debug("Could not inspect RaceResult config for {}: {}", eventId, ex.getMessage());
            return List.of();
        }
    }

    /**
     * Extracts individual running distances from a {@code my.raceresult.com} config payload.
     * Supports explicit km/m labels, cross-country lap counts (e.g. Balkan Cross Country Championships
     * 4/6/8/10 km), and merges multiple contests sharing the same distance via {@code #contest=id1,id2}.
     */
    public List<DiscoveredRace.DiscoveredDistance> parseRaceResultContests(
            String eventId,
            String eventName,
            RaceSurface surface,
            String configJson
    ) throws IOException {
        JsonNode root = objectMapper.readTree(configJson);
        JsonNode contests = root.path("contests");
        if (!contests.isObject()) {
            return List.of();
        }

        // Inspect split counts per contest (used when contest names omit distance, e.g. "Junior Women", "Men U23")
        Map<String, Integer> lapCountByContest = new LinkedHashMap<>();
        JsonNode splits = root.path("splits");
        if (splits.isArray()) {
            for (JsonNode split : splits) {
                String cId = split.path("Contest").asText("").trim();
                String sName = split.path("Name").asText("").trim().toLowerCase(Locale.ROOT);
                if (cId.isEmpty() || "0".equals(cId)) continue;
                if (sName.startsWith("lap") || sName.equals("finish")) {
                    lapCountByContest.merge(cId, 1, Integer::sum);
                }
            }
        }

        Map<String, ContestDistanceGroup> byLabel = new LinkedHashMap<>();
        String fallbackContestId = null;
        String fallbackContestLabel = null;

        Iterator<Map.Entry<String, JsonNode>> fields = contests.fields();
        while (fields.hasNext() && byLabel.size() < 12) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String contestId = entry.getKey().trim();
            String contestLabel = entry.getValue().asText("").trim();
            if (contestLabel.isBlank() || ResultSanityValidator.isNonRunningRoute(contestLabel)) {
                continue;
            }
            String lowerLabel = contestLabel.toLowerCase(Locale.ROOT);
            if (lowerLabel.contains("team") || lowerLabel.contains("отбор") || lowerLabel.contains("училищ")) {
                continue;
            }
            BigDecimal km = parseDistanceKm(contestLabel);
            if (km == null || km.compareTo(new BigDecimal("0.4")) < 0) {
                km = inferContestDistanceKm(eventName, contestId, contestLabel, surface, lapCountByContest);
            }
            if (km == null || km.compareTo(new BigDecimal("0.4")) < 0) {
                if (fallbackContestId == null || lowerLabel.contains("open") || lowerLabel.contains("индивид")) {
                    fallbackContestId = contestId;
                    fallbackContestLabel = contestLabel;
                }
                continue;
            }
            String cleanLabel = km.stripTrailingZeros().toPlainString() + " km";
            BigDecimal resolvedKm = km;
            byLabel.computeIfAbsent(cleanLabel, k -> new ContestDistanceGroup(cleanLabel, resolvedKm))
                    .contestIds.add(contestId);
        }

        if (byLabel.isEmpty() && fallbackContestId != null) {
            BigDecimal fallbackKm = inferFallbackDistanceKm(eventName + " " + fallbackContestLabel, surface);
            String label = surface == RaceSurface.CROSS_COUNTRY
                    ? fallbackKm.stripTrailingZeros().toPlainString() + " km"
                    : "Main Course";
            ContestDistanceGroup group = new ContestDistanceGroup(label, fallbackKm);
            group.contestIds.add(fallbackContestId);
            byLabel.put(label, group);
        }

        List<DiscoveredRace.DiscoveredDistance> result = new ArrayList<>();
        for (ContestDistanceGroup group : byLabel.values()) {
            String feedUrl = "https://my.raceresult.com/" + eventId
                    + "/results#contest=" + String.join(",", group.contestIds);
            result.add(new DiscoveredRace.DiscoveredDistance(
                    group.label, group.km, estimateElevation(group.km, surface), "my-raceresult", feedUrl
            ));
        }
        return result;
    }

    private BigDecimal inferContestDistanceKm(
            String eventName,
            String contestId,
            String contestLabel,
            RaceSurface surface,
            Map<String, Integer> lapCountByContest
    ) {
        if (surface != RaceSurface.CROSS_COUNTRY) {
            return null;
        }
        String lowerEvent = eventName == null ? "" : eventName.toLowerCase(Locale.ROOT);
        String lower = contestLabel.toLowerCase(Locale.ROOT);
        boolean isWomen = lower.contains("women") || lower.contains("female")
                || lower.contains("жени") || lower.contains("девойк") || lower.contains("момичет");
        boolean isMen = !isWomen && (lower.contains("men") || lower.contains("male")
                || lower.contains("мъже") || lower.contains("mъже")
                || lower.contains("юнош") || lower.contains("момчет"));

        // Крос "Диана" – Ямбол uses shorter local park loops (1 / 1.5 / 2 / 3 / 5 km, with 2x2.5 km = 5 km for Seniors & Mass Start)
        if (lowerEvent.contains("диана") || lowerEvent.contains("diana")) {
            if (lower.contains("масов") || lower.contains("mass")) return new BigDecimal("5");
            if (lower.contains("u16") || lower.contains("под 16")) return isWomen ? new BigDecimal("1") : new BigDecimal("1.5");
            if (lower.contains("u18") || lower.contains("под 18")) return isWomen ? new BigDecimal("1.5") : new BigDecimal("2");
            if (lower.contains("u20") || lower.contains("под 20") || lower.contains("junior")) {
                return isWomen ? new BigDecimal("2") : new BigDecimal("3");
            }
            if (isWomen || isMen) return new BigDecimal("5");
            return null;
        }

        boolean isChampionship = lowerEvent.contains("balkan") || lowerEvent.contains("балкан")
                || lowerEvent.contains("национал") || lowerEvent.contains("national")
                || lowerEvent.contains("шампионат") || lowerEvent.contains("championship")
                || lowerEvent.contains("дп ");

        // Official Balkan / National Cross Country championships use 1 km loops (Lap1..LapN + Finish -> N+1 km).
        // Never assume laps == 2 means 2 km on local non-championship cross-country races (often 2x2.5 km = 5 km).
        Integer laps = lapCountByContest.get(contestId);
        if (laps != null && ((isChampionship && laps >= 2 && laps <= 12) || (laps >= 4 && laps <= 12))) {
            return BigDecimal.valueOf(laps);
        }

        if (lower.contains("масов") || lower.contains("mass")) {
            return new BigDecimal("5");
        }
        if (lower.contains("u16") || lower.contains("под 16")) return new BigDecimal("2");
        if (lower.contains("u18") || lower.contains("под 18")) return isWomen ? new BigDecimal("3") : new BigDecimal("4");
        if (lower.contains("u20") || lower.contains("под 20") || lower.contains("junior") || lower.contains("юнош") || lower.contains("девойк")) {
            return isWomen ? new BigDecimal("4") : new BigDecimal("6");
        }
        if (lower.contains("u23") || lower.contains("под 23")) {
            return isWomen ? new BigDecimal("6") : new BigDecimal("8");
        }
        if (isWomen) return isChampionship ? new BigDecimal("8") : new BigDecimal("5");
        if (isMen) return isChampionship ? new BigDecimal("10") : new BigDecimal("5");
        return null;
    }

    private static final class ContestDistanceGroup {
        final String label;
        final BigDecimal km;
        final List<String> contestIds = new ArrayList<>();

        ContestDistanceGroup(String label, BigDecimal km) {
            this.label = label;
            this.km = km;
        }
    }

    private BigDecimal inferFallbackDistanceKm(String text, RaceSurface surface) {
        String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (lower.contains("vertical") || lower.contains("вертикал")) {
            return new BigDecimal("1.50");
        }
        if (lower.contains("копитото") || lower.contains("изкачване")) {
            return new BigDecimal("5.00");
        }
        if (surface == RaceSurface.CROSS_COUNTRY) {
            return new BigDecimal("6.00");
        }
        return new BigDecimal("8.00");
    }

    private void extractEventUrls(String html, Set<String> out, int maxToCollect) {
        Matcher m = EVENT_LINK_PATTERN.matcher(html);
        while (m.find() && out.size() < maxToCollect) {
            out.add(m.group(1).trim());
        }
    }

    private String cleanTitle(String rawTitle) {
        if (rawTitle == null) return "";
        String decoded = rawTitle
                .replace("&#8211;", "-")
                .replace("&#8212;", "-")
                .replace("&#8217;", "'")
                .replace("&#39;", "'")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replaceAll("\\s+", " ")
                .trim();
        return decoded
                .replaceAll("\\s*[-–—|]\\s*Времеизмерване.*$", "")
                .replaceAll("\\s*[-–—|]\\s*Race Timing BG.*$", "")
                .replaceAll("\\s*[-–—|]\\s*(?:Results|Резултати)\\s*$", "")
                .trim();
    }

    private OffsetDateTime extractDate(String title, String url) {
        Matcher tm = BG_DATE_PATTERN.matcher(title);
        if (tm.find()) {
            try {
                LocalDate d = LocalDate.parse(tm.group(1), BG_DATE);
                return OffsetDateTime.of(d, LocalTime.of(9, 0), ZoneOffset.ofHours(2));
            } catch (Exception ignored) {
                // try URL fallback
            }
        }
        Matcher um = URL_DATE_PATTERN.matcher(url);
        if (um.find()) {
            try {
                int day = Integer.parseInt(um.group(1));
                int month = Integer.parseInt(um.group(2));
                int year = Integer.parseInt(um.group(3));
                return OffsetDateTime.of(LocalDate.of(year, month, day), LocalTime.of(9, 0), ZoneOffset.ofHours(2));
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private BigDecimal parseDistanceKm(String text) {
        if (text == null) return null;
        String lower = text.toLowerCase(Locale.ROOT);
        Matcher km = KM_PATTERN.matcher(lower);
        if (km.find()) {
            try {
                return new BigDecimal(km.group(1).replace(',', '.'));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        if (lower.contains("полумаратон") || lower.contains("half marathon") || lower.contains("half")) {
            return new BigDecimal("21.10");
        }
        if (lower.contains("маратон") || lower.contains("marathon")) {
            return new BigDecimal("42.20");
        }
        Matcher m = M_PATTERN.matcher(lower);
        if (m.find()) {
            try {
                double meters = Double.parseDouble(m.group(1));
                if (meters >= 400 && meters <= 10000) {
                    return BigDecimal.valueOf(meters / 1000.0);
                }
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private RaceSurface detectSurface(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("крос") || lower.contains("cross country") || lower.contains("cross-country")) {
            return RaceSurface.CROSS_COUNTRY;
        }
        if (lower.contains("писта") || lower.contains("стадион") || lower.contains("track")) {
            return RaceSurface.TRACK;
        }
        if (lower.contains("trail") || lower.contains("трейл") || lower.contains("ultra")
                || lower.contains("ултра") || lower.contains("vertical") || lower.contains("вертикал")
                || lower.contains("копитото") || lower.contains("планин") || lower.contains("емине") || lower.contains("emine")
                || lower.contains("върхове") || lower.contains("връх") || lower.contains("skyrun") || lower.contains("sky run")) {
            return RaceSurface.TRAIL;
        }
        return RaceSurface.ROAD;
    }

    private int estimateElevation(BigDecimal km, RaceSurface surface) {
        return switch (surface) {
            case TRAIL -> (int) Math.round(km.doubleValue() * 35);
            case CROSS_COUNTRY -> (int) Math.round(km.doubleValue() * 14);
            case TRACK -> 0;
            case ROAD -> (int) Math.round(km.doubleValue() * 6);
        };
    }

    private String inferCity(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("софия") || lower.contains("sofia") || lower.contains("копитото") || lower.contains("витоша")) return "Sofia";
        if (lower.contains("пловдив") || lower.contains("plovdiv")) return "Plovdiv";
        if (lower.contains("варна") || lower.contains("varna")) return "Varna";
        if (lower.contains("бургас") || lower.contains("burgas")) return "Burgas";
        if (lower.contains("ямбол") || lower.contains("yambol")) return "Yambol";
        if (lower.contains("русе") || lower.contains("ruse")) return "Ruse";
        if (lower.contains("стара загора") || lower.contains("stara zagora")) return "Stara Zagora";
        if (lower.contains("луковит") || lower.contains("lukovit")) return "Lukovit";
        if (lower.contains("поморие") || lower.contains("pomorie")) return "Pomorie";
        if (lower.contains("хисаря") || lower.contains("hisarya")) return "Hisarya";
        if (lower.contains("вършец") || lower.contains("varshets")) return "Varshets";
        if (lower.contains("нови пазар") || lower.contains("novi pazar")) return "Novi Pazar";
        if (lower.contains("плевен") || lower.contains("pleven")) return "Pleven";
        if (lower.contains("видин") || lower.contains("vidin")) return "Vidin";
        if (lower.contains("велико търново") || lower.contains("tarnovo")) return "Veliko Tarnovo";
        return "Bulgaria";
    }

    private String extractFirst(String text, Pattern pattern) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1).trim() : "";
    }

    private String fetch(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(12))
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
            log.warn("Failed fetching {}: {}", url, ex.getMessage());
            return null;
        }
    }

    private java.util.concurrent.CompletableFuture<String> fetchAsync(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", "RunHub-Discovery/1.0")
                .GET()
                .build();
        return httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenApply(resp -> (resp.statusCode() >= 200 && resp.statusCode() < 300) ? resp.body() : null)
                .exceptionally(ex -> null);
    }
}
