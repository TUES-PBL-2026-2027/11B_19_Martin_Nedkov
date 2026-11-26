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
    private static final Pattern KM_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:km|км|k)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern M_PATTERN = Pattern.compile("\\b(\\d{3,4})\\s*(?:m|м)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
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
        int limit = Math.min(Math.max(yearsBack * 70, maxEvents * 4), 220);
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

        List<DiscoveredRace> races = new ArrayList<>();
        for (String eventUrl : urls) {
            if (races.size() >= limit) break;
            try {
                String html = fetch(eventUrl);
                if (html == null) continue;
                DiscoveredRace parsed = parseEventPage(eventUrl, html);
                if (parsed == null) continue;
                if (parsed.startDate().getYear() < minYear) continue;
                races.add(parsed);
            } catch (Exception ex) {
                log.warn("Failed parsing RaceTimingBG event {}: {}", eventUrl, ex.getMessage());
            }
        }
        return races;
    }

    public DiscoveredRace parseEventPage(String eventUrl, String html) {
        return parseEventPage(eventUrl, html, true);
    }

    public DiscoveredRace parseEventPage(String eventUrl, String html, boolean fetchContests) {
        String rawTitle = extractFirst(html, TITLE_PATTERN);
        String cleanedTitle = cleanTitle(rawTitle);
        if (cleanedTitle.isBlank() || ResultSanityValidator.hasNonRunningSportKeyword(cleanedTitle)) {
            return null;
        }

        OffsetDateTime startDate = extractDate(cleanedTitle, eventUrl);
        if (startDate == null) {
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
        List<DiscoveredRace.DiscoveredDistance> distances = (fetchContests && !rrEventId.isEmpty() && status == RaceStatus.COMPLETED)
                ? fetchRaceResultContests(rrEventId, displayName, surface)
                : List.of();

        if (distances.isEmpty()) {
            BigDecimal guessedKm = parseDistanceKm(displayName);
            BigDecimal km = guessedKm != null ? guessedKm : inferFallbackDistanceKm(displayName, surface);
            String label = km.stripTrailingZeros().toPlainString() + " km";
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
            JsonNode root = objectMapper.readTree(configJson);
            JsonNode contests = root.path("contests");
            if (!contests.isObject()) {
                return List.of();
            }

            Map<String, DiscoveredRace.DiscoveredDistance> byLabel = new LinkedHashMap<>();
            String fallbackContestId = null;
            String fallbackContestLabel = null;

            Iterator<Map.Entry<String, JsonNode>> fields = contests.fields();
            while (fields.hasNext() && byLabel.size() < 5) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String contestId = entry.getKey();
                String contestLabel = entry.getValue().asText("").trim();
                if (contestLabel.isBlank() || ResultSanityValidator.isNonRunningRoute(contestLabel)) {
                    continue;
                }
                String lowerLabel = contestLabel.toLowerCase(Locale.ROOT);
                if (lowerLabel.contains("team") || lowerLabel.contains("отбор")) {
                    continue;
                }
                BigDecimal km = parseDistanceKm(contestLabel);
                if (km == null || km.compareTo(new BigDecimal("0.4")) < 0) {
                    if (fallbackContestId == null || lowerLabel.contains("open") || lowerLabel.contains("индивид")) {
                        fallbackContestId = contestId;
                        fallbackContestLabel = contestLabel;
                    }
                    continue;
                }
                String cleanLabel = km.stripTrailingZeros().toPlainString() + " km";
                String feedUrl = "https://my.raceresult.com/" + eventId + "/results#contest=" + contestId;
                byLabel.putIfAbsent(cleanLabel, new DiscoveredRace.DiscoveredDistance(
                        cleanLabel, km, estimateElevation(km, surface), "my-raceresult", feedUrl
                ));
            }

            if (byLabel.isEmpty() && fallbackContestId != null) {
                BigDecimal fallbackKm = inferFallbackDistanceKm(eventName + " " + fallbackContestLabel, surface);
                String label = fallbackKm.stripTrailingZeros().toPlainString() + " km";
                String feedUrl = "https://my.raceresult.com/" + eventId + "/results#contest=" + fallbackContestId;
                byLabel.put(label, new DiscoveredRace.DiscoveredDistance(
                        label, fallbackKm, estimateElevation(fallbackKm, surface), "my-raceresult", feedUrl
                ));
            }

            return new ArrayList<>(byLabel.values());
        } catch (Exception ex) {
            log.debug("Could not inspect RaceResult config for {}: {}", eventId, ex.getMessage());
            return List.of();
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
        return new BigDecimal("10.00");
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
                || lower.contains("копитото") || lower.contains("планин") || lower.contains("емине") || lower.contains("emine")) {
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
}
