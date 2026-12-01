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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Automatically discovers official race results from RunBG Trail Series (https://trailseries.bg),
 * including Buhovo Half Marathon, Baba Marta Run, Golyam/Malak Sechko, Lyulin Trail, and Cactus Run.
 */
@Component
public class TrailSeriesDiscoverySource implements RaceDiscoverySource {

    private static final Logger log = LoggerFactory.getLogger(TrailSeriesDiscoverySource.class);

    private static final String HOME_URL = "https://trailseries.bg/";
    private static final Pattern RESULTS_LINK_PATTERN = Pattern.compile(
            "https://trailseries\\.bg/([a-z0-9-]+-results/?)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TITLE_PATTERN = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern PUB_DATE_PATTERN = Pattern.compile(
            "(?:article:published_time\"[^>]*content=\"|\"datePublished\"\\s*:\\s*\")(\\d{4}-\\d{2}-\\d{2})",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SECTION_DIST_PATTERN = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s*(?:KM|КМ)\\s*[-–—:]?\\s*(?:МЪЖЕ|ЖЕНИ|MEN|WOMEN)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private final HttpClient httpClient;

    public TrailSeriesDiscoverySource() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getSourceKey() {
        return "trailseries-discovery";
    }

    @Override
    public String getDisplayName() {
        return "RunBG Trail Series (trailseries.bg)";
    }

    @Override
    public List<DiscoveredRace> discoverRaces(int maxEvents) {
        String homeHtml = fetchHtml(HOME_URL);
        if (homeHtml == null) {
            return List.of();
        }

        int limit = Math.max(3, Math.min(maxEvents, 6));
        Set<String> urls = new LinkedHashSet<>();
        Matcher m = RESULTS_LINK_PATTERN.matcher(homeHtml);
        while (m.find() && urls.size() < limit) {
            String fullUrl = m.group(0);
            if (!fullUrl.endsWith("/")) {
                fullUrl += "/";
            }
            urls.add(fullUrl);
        }

        List<DiscoveredRace> races = new ArrayList<>();
        for (String pageUrl : urls) {
            try {
                String html = fetchHtml(pageUrl);
                if (html == null) continue;
                DiscoveredRace race = parseEventPage(pageUrl, html);
                if (race != null) {
                    races.add(race);
                }
            } catch (Exception ex) {
                log.warn("Failed parsing TrailSeries event {}: {}", pageUrl, ex.getMessage());
            }
        }
        return races;
    }

    @Override
    public List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        int minYear = LocalDate.now().getYear() - Math.min(Math.max(yearsBack, 1), 5);
        int limit = Math.min(Math.max(maxEvents, 6), 45);
        Set<String> urls = new LinkedHashSet<>();

        List<String> indexPages = List.of(
                HOME_URL,
                "https://trailseries.bg/results/",
                "https://trailseries.bg/page/2/",
                "https://trailseries.bg/page/3/",
                "https://trailseries.bg/page/4/",
                "https://trailseries.bg/page/5/"
        );

        for (String indexUrl : indexPages) {
            if (urls.size() >= limit) break;
            String html = fetchHtml(indexUrl);
            if (html == null) continue;
            Matcher m = RESULTS_LINK_PATTERN.matcher(html);
            while (m.find() && urls.size() < limit) {
                String fullUrl = m.group(0);
                if (!fullUrl.endsWith("/")) {
                    fullUrl += "/";
                }
                urls.add(fullUrl);
            }
        }

        List<DiscoveredRace> races = new ArrayList<>();
        for (String pageUrl : urls) {
            try {
                String html = fetchHtml(pageUrl);
                if (html == null) continue;
                DiscoveredRace race = parseEventPage(pageUrl, html);
                if (race != null && race.startDate().getYear() >= minYear) {
                    races.add(race);
                }
            } catch (Exception ex) {
                log.warn("Failed parsing historical TrailSeries event {}: {}", pageUrl, ex.getMessage());
            }
        }
        return races;
    }

    public DiscoveredRace parseEventPage(String pageUrl, String html) {
        String rawTitle = extractFirst(html, TITLE_PATTERN);
        String name = cleanTitle(rawTitle);
        if (name.isBlank()) {
            return null;
        }

        OffsetDateTime startDate = extractDate(html, pageUrl);
        String city = inferCity(name + " " + pageUrl);

        Map<String, DiscoveredRace.DiscoveredDistance> uniqueDistances = new LinkedHashMap<>();
        String plainText = html.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ");
        Matcher dm = SECTION_DIST_PATTERN.matcher(plainText);
        while (dm.find()) {
            BigDecimal km = new BigDecimal(dm.group(1).replace(',', '.'));
            if (km.compareTo(BigDecimal.ZERO) <= 0) continue;
            String kmStr = km.stripTrailingZeros().toPlainString();
            String label = kmStr + " km";
            int estimatedElev = (int) Math.round(km.doubleValue() * 34);
            uniqueDistances.putIfAbsent(label, new DiscoveredRace.DiscoveredDistance(
                    label,
                    km,
                    estimatedElev,
                    "trailseries-bg",
                    pageUrl + "#dist=" + kmStr
            ));
        }

        if (uniqueDistances.isEmpty()) {
            uniqueDistances.put("15 km", new DiscoveredRace.DiscoveredDistance(
                    "15 km", new BigDecimal("15.00"), 450, "trailseries-bg", pageUrl
            ));
        }

        String pathSlug = pageUrl.replaceAll("^https?://[^/]+/", "").replaceAll("/$", "");
        String slug = BulgarianTransliterator.toSlug("trailseries-" + pathSlug);

        return new DiscoveredRace(
                slug,
                name,
                city,
                city.equals("Sofia") ? "Sofia-grad" : city,
                startDate,
                RaceSurface.TRAIL,
                RaceStatus.COMPLETED,
                "RunBG Trail Series",
                "https://trailseries.bg",
                pageUrl,
                pageUrl,
                new ArrayList<>(uniqueDistances.values())
        );
    }

    private String cleanTitle(String rawTitle) {
        if (rawTitle == null) return "";
        String decoded = rawTitle
                .replace("&#8211;", "–")
                .replace("&#8212;", "—")
                .replace("&#8217;", "'")
                .replace("&#39;", "'")
                .replace("&amp;", "&")
                .replaceAll("\\s+", " ")
                .trim();
        return decoded
                .replaceAll("\\s*[–—-]\\s*Results\\s*[–—-]\\s*RunBG Trail Series.*$", "")
                .replaceAll("\\s*[–—-]\\s*RunBG Trail Series.*$", "")
                .trim();
    }

    private OffsetDateTime extractDate(String html, String pageUrl) {
        String isoDate = extractFirst(html, PUB_DATE_PATTERN);
        if (!isoDate.isBlank()) {
            try {
                LocalDate date = LocalDate.parse(isoDate);
                return OffsetDateTime.of(date, LocalTime.of(9, 0), ZoneOffset.ofHours(2));
            } catch (Exception ignored) {
                // fallback below
            }
        }
        Matcher ym = Pattern.compile("(2\\d)-results").matcher(pageUrl);
        int year = ym.find() ? 2000 + Integer.parseInt(ym.group(1)) : LocalDate.now().getYear();
        return OffsetDateTime.of(LocalDate.of(year, 3, 1), LocalTime.of(9, 0), ZoneOffset.ofHours(2));
    }

    private String inferCity(String text) {
        String lower = text.toLowerCase();
        if (lower.contains("hills") || lower.contains("plovdiv") || lower.contains("пловдив")) {
            return "Plovdiv";
        }
        return "Sofia";
    }

    private String extractFirst(String text, Pattern pattern) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1) : "";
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
            return null;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException ex) {
            log.warn("Failed fetching TrailSeries {}: {}", url, ex.getMessage());
            return null;
        }
    }
}
