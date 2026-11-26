package bg.runscore.domain.discovery;

import bg.runscore.domain.importer.ResultSanityValidator;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Discovers upcoming Bulgarian road, trail, cross-country, and track running races from
 * Календар Бягане (https://www.kalendarbyagane.com/kalendar/), Bulgaria's most comprehensive
 * community running calendar (150+ events nationwide).
 */
@Component
public class KalendarByaganeDiscoverySource implements RaceDiscoverySource {

    private static final Logger log = LoggerFactory.getLogger(KalendarByaganeDiscoverySource.class);

    private static final String CALENDAR_URL = "https://www.kalendarbyagane.com/kalendar/";

    private static final Pattern CARD_OPEN_TAG = Pattern.compile(
            "<a\\s+([^>]*class=\"[^\"]*race-card[^\"]*\"[^>]*)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern ATTR_PATTERN = Pattern.compile(
            "([a-z0-9-]+)=\"([^\"]*)\"",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern KM_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:km|км)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final DateTimeFormatter COMPACT_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final HttpClient httpClient;

    public KalendarByaganeDiscoverySource() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getSourceKey() {
        return "kalendarbyagane-discovery";
    }

    @Override
    public String getDisplayName() {
        return "Календар Бягане (kalendarbyagane.com)";
    }

    @Override
    public List<DiscoveredRace> discoverRaces(int maxEvents) {
        String html = fetchHtml(CALENDAR_URL);
        if (html == null) {
            return List.of();
        }
        List<DiscoveredRace> parsed = parseCalendarHtml(html);
        int limit = Math.min(Math.max(maxEvents * 3, 40), 120);
        return parsed.size() > limit ? parsed.subList(0, limit) : parsed;
    }

    @Override
    public List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        // KalendarByagane focuses on upcoming Bulgarian calendar; pull up to 120 upcoming races cleanly
        return discoverRaces(40);
    }

    public List<DiscoveredRace> parseCalendarHtml(String html) {
        Map<String, DiscoveredRace> bySlug = new LinkedHashMap<>();
        Matcher tagMatcher = CARD_OPEN_TAG.matcher(html);

        while (tagMatcher.find()) {
            Map<String, String> attrs = parseAttributes(tagMatcher.group(1));
            String href = attrs.getOrDefault("href", "").trim();
            String rawName = decodeEntities(attrs.getOrDefault("data-name", "")).trim();
            String rawDate = attrs.getOrDefault("data-date", "").trim();
            String rawCounty = decodeEntities(attrs.getOrDefault("data-county", "")).trim();
            String rawType = decodeEntities(attrs.getOrDefault("data-race-type", "")).trim();
            String rawDistance = decodeEntities(attrs.getOrDefault("data-distance", "")).trim();
            String rawLocation = decodeEntities(attrs.getOrDefault("data-location", "")).trim();

            if (rawName.isBlank() || rawDate.length() != 8) continue;
            if (ResultSanityValidator.hasNonRunningSportKeyword(rawName)
                    || ResultSanityValidator.isNonRunningRoute(rawType)) {
                continue;
            }

            OffsetDateTime startDate;
            try {
                LocalDate date = LocalDate.parse(rawDate, COMPACT_DATE);
                startDate = OffsetDateTime.of(date, LocalTime.of(9, 0), ZoneOffset.ofHours(2));
            } catch (Exception ex) {
                continue;
            }

            RaceSurface surface = detectSurface(rawType + " " + rawName);
            RaceStatus status = startDate.toLocalDate().isBefore(LocalDate.now())
                    ? RaceStatus.COMPLETED
                    : RaceStatus.UPCOMING;

            // Only keep upcoming/current races from KalendarByagane (completed results come from timing providers)
            if (status != RaceStatus.UPCOMING) {
                continue;
            }

            String city = normalizeCity(rawCounty, rawLocation);
            List<DiscoveredRace.DiscoveredDistance> distances = parseDistances(rawDistance, surface);
            if (distances.isEmpty()) {
                distances = List.of(new DiscoveredRace.DiscoveredDistance(
                        "10 km", new BigDecimal("10.00"), surface == RaceSurface.TRAIL ? 350 : 50, null, null
                ));
            }

            String fullUrl = href.startsWith("http")
                    ? href
                    : "https://www.kalendarbyagane.com" + (href.startsWith("/") ? href : "/" + href);

            String nameWithYear = rawName.matches(".*\\b(19|20)\\d{2}\\b.*")
                    ? rawName
                    : rawName + " " + startDate.getYear();
            String slug = BulgarianTransliterator.toSlug("kb-" + rawName + "-" + startDate.getYear());

            bySlug.putIfAbsent(slug, new DiscoveredRace(
                    slug,
                    nameWithYear,
                    city,
                    rawCounty.isBlank() ? city : rawCounty,
                    startDate,
                    surface,
                    status,
                    "Календар Бягане",
                    fullUrl,
                    fullUrl,
                    null,
                    distances
            ));
        }

        return new ArrayList<>(bySlug.values());
    }

    private List<DiscoveredRace.DiscoveredDistance> parseDistances(String rawDistance, RaceSurface surface) {
        Map<String, DiscoveredRace.DiscoveredDistance> unique = new LinkedHashMap<>();
        if (rawDistance != null && !rawDistance.isBlank()) {
            Matcher m = KM_PATTERN.matcher(rawDistance);
            while (m.find() && unique.size() < 5) {
                try {
                    BigDecimal km = new BigDecimal(m.group(1).replace(',', '.'));
                    if (km.compareTo(BigDecimal.ZERO) <= 0) continue;
                    String label = km.stripTrailingZeros().toPlainString() + " km";
                    int elev = switch (surface) {
                        case TRAIL -> (int) Math.round(km.doubleValue() * 35);
                        case CROSS_COUNTRY -> (int) Math.round(km.doubleValue() * 14);
                        case TRACK -> 0;
                        case ROAD -> (int) Math.round(km.doubleValue() * 6);
                    };
                    unique.putIfAbsent(label, new DiscoveredRace.DiscoveredDistance(label, km, elev, null, null));
                } catch (NumberFormatException ignored) {
                    // skip unparseable token
                }
            }
        }
        return new ArrayList<>(unique.values());
    }

    private RaceSurface detectSurface(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("крос") || lower.contains("cross")) {
            return RaceSurface.CROSS_COUNTRY;
        }
        if (lower.contains("писта") || lower.contains("стадион") || lower.contains("track")) {
            return RaceSurface.TRACK;
        }
        if (lower.contains("трейл") || lower.contains("trail") || lower.contains("планин")
                || lower.contains("ултра") || lower.contains("ultra") || lower.contains("vertical")) {
            return RaceSurface.TRAIL;
        }
        return RaceSurface.ROAD;
    }

    private String normalizeCity(String county, String location) {
        String source = !county.isBlank() ? county : location;
        if (source == null || source.isBlank()) return "Bulgaria";
        String lower = source.toLowerCase(Locale.ROOT);
        if (lower.contains("софия") || lower.contains("sofia")) return "Sofia";
        if (lower.contains("пловдив") || lower.contains("plovdiv")) return "Plovdiv";
        if (lower.contains("варна") || lower.contains("varna")) return "Varna";
        if (lower.contains("бургас") || lower.contains("burgas")) return "Burgas";
        if (lower.contains("плевен") || lower.contains("pleven")) return "Pleven";
        if (lower.contains("русе") || lower.contains("ruse")) return "Ruse";
        if (lower.contains("стара загора") || lower.contains("stara zagora")) return "Stara Zagora";
        if (lower.contains("благоевград") || lower.contains("банско")) return "Blagoevgrad";
        if (lower.contains("велико търново")) return "Veliko Tarnovo";
        if (lower.contains("видин") || lower.contains("белоградчик")) return "Vidin";
        if (lower.contains("габрово")) return "Gabrovo";
        if (lower.contains("смолян")) return "Smolyan";
        return county.isBlank() ? "Bulgaria" : county;
    }

    private Map<String, String> parseAttributes(String openTagBody) {
        Map<String, String> map = new LinkedHashMap<>();
        Matcher m = ATTR_PATTERN.matcher(openTagBody);
        while (m.find()) {
            map.put(m.group(1).toLowerCase(Locale.ROOT), m.group(2));
        }
        return map;
    }

    private String decodeEntities(String raw) {
        if (raw == null) return "";
        return raw
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&amp;", "&")
                .replace("&nbsp;", " ")
                .trim();
    }

    private String fetchHtml(String url) {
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
            log.warn("Failed fetching KalendarByagane {}: {}", url, ex.getMessage());
            return null;
        }
    }
}
