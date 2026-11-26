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
import java.time.YearMonth;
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
 * Automatically discovers upcoming Bulgarian running & trail events from Tracksport.Live
 * monthly calendar pages (https://tracksport.live/events/{year}/{month}).
 */
@Component
public class TracksportCalendarDiscoverySource implements RaceDiscoverySource {

    private static final Logger log = LoggerFactory.getLogger(TracksportCalendarDiscoverySource.class);

    private static final Pattern CARD_PATTERN = Pattern.compile(
            "<a\\s+href=\"(https://tracksport\\.live/[er]/[^\"]+)\"\\s+class=\"event-card\">(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern DATE_PATTERN = Pattern.compile(
            "class=\"event-date\"[^>]*>.*?<span[^>]*>(.*?)</span>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern SINGLE_DATE_PATTERN = Pattern.compile("\\b(\\d{1,2}\\s+[A-Za-z]{3}\\s+\\d{4})\\b");
    private static final Pattern TITLE_PATTERN = Pattern.compile(
            "<h3\\s+class=\"event-title\"[^>]*>(.*?)</h3>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern ORGANIZER_PATTERN = Pattern.compile(
            "class=\"event-organiser\"[^>]*>.*?<span[^>]*>(.*?)</span>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern LOCATION_PATTERN = Pattern.compile(
            "class=\"event-location\"[^>]*>.*?<span[^>]*>(.*?)</span>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern ROUTE_BADGE_PATTERN = Pattern.compile(
            "class=\"route-badge-mini\"[^>]*>(.*?)</span>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern ROUTE_LINK_PATTERN = Pattern.compile(
            "href=\"(https://tracksport\\.live/r/[^\"]+/route/([^\"]+))\"",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern KM_NUMBER = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*k(?:m)?\\b", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter EN_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final HttpClient httpClient;

    public TracksportCalendarDiscoverySource() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getSourceKey() {
        return "tracksport-calendar";
    }

    @Override
    public String getDisplayName() {
        return "Tracksport.Live Bulgarian Races & Results";
    }

    @Override
    public List<DiscoveredRace> discoverRaces(int maxEvents) {
        Map<String, DiscoveredRace> bySlug = new LinkedHashMap<>();
        YearMonth current = YearMonth.now();

        // 1. Scan past 8 months first for completed /r/ races with real official results
        int completedLimit = Math.max(24, maxEvents * 2);
        int completedCount = 0;
        for (int offset = -8; offset <= -1 && completedCount < completedLimit && bySlug.size() < maxEvents * 3; offset++) {
            YearMonth ym = current.plusMonths(offset);
            String url = "https://tracksport.live/events/" + ym.getYear() + "/" + ym.getMonthValue();
            String html = fetchHtml(url);
            if (html == null) continue;

            for (DiscoveredRace race : parseCalendarPage(html)) {
                if (race.status() == RaceStatus.COMPLETED && race.websiteUrl().contains("/r/")) {
                    DiscoveredRace withRoutes = enrichWithResultRoutes(race);
                    if (bySlug.putIfAbsent(withRoutes.slug(), withRoutes) == null) {
                        completedCount++;
                    }
                }
                if (completedCount >= completedLimit || bySlug.size() >= maxEvents * 3) break;
            }
        }

        // 2. Scan current + next 6 months for upcoming Bulgarian events
        for (int offset = 0; offset <= 6 && bySlug.size() < maxEvents * 2; offset++) {
            YearMonth ym = current.plusMonths(offset);
            String url = "https://tracksport.live/events/" + ym.getYear() + "/" + ym.getMonthValue();
            String html = fetchHtml(url);
            if (html == null) continue;

            for (DiscoveredRace race : parseCalendarPage(html)) {
                if (race.status() == RaceStatus.COMPLETED && race.websiteUrl().contains("/r/") && completedCount < completedLimit) {
                    race = enrichWithResultRoutes(race);
                    completedCount++;
                }
                bySlug.putIfAbsent(race.slug(), race);
                if (bySlug.size() >= maxEvents * 2) break;
            }
        }
        return new ArrayList<>(bySlug.values());
    }

    @Override
    public List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        int monthsBack = Math.min(Math.max(yearsBack, 1), 5) * 12;
        int limit = Math.min(Math.max(yearsBack * 80, maxEvents * 6), 240);
        Map<String, DiscoveredRace> bySlug = new LinkedHashMap<>();
        YearMonth current = YearMonth.now();

        for (int offset = -1; offset >= -monthsBack && bySlug.size() < limit; offset--) {
            YearMonth ym = current.plusMonths(offset);
            String url = "https://tracksport.live/events/" + ym.getYear() + "/" + ym.getMonthValue();
            String html = fetchHtml(url);
            if (html == null) continue;

            for (DiscoveredRace race : parseCalendarPage(html)) {
                if (race.status() == RaceStatus.COMPLETED && race.websiteUrl().contains("/r/")) {
                    DiscoveredRace withRoutes = enrichWithResultRoutes(race);
                    bySlug.putIfAbsent(withRoutes.slug(), withRoutes);
                }
                if (bySlug.size() >= limit) break;
            }
        }
        return new ArrayList<>(bySlug.values());
    }

    public List<DiscoveredRace> parseCalendarPage(String html) {
        List<DiscoveredRace> races = new ArrayList<>();
        Matcher cardMatcher = CARD_PATTERN.matcher(html);

        while (cardMatcher.find()) {
            String eventUrl = cardMatcher.group(1).trim();
            if (eventUrl.contains("/terms/")) continue;
            String body = cardMatcher.group(2);

            String title = clean(extractGroup(body, TITLE_PATTERN));
            if (title.isBlank() || !isRunningEvent(title)) continue;

            String rawDate = clean(extractGroup(body, DATE_PATTERN));
            OffsetDateTime startDate = parseDate(rawDate);
            if (startDate == null) continue;

            String organizer = clean(extractGroup(body, ORGANIZER_PATTERN));
            String location = clean(extractGroup(body, LOCATION_PATTERN));
            String city = extractCity(location);
            RaceSurface surface = detectSurface(title + " " + organizer);
            RaceStatus status = (eventUrl.contains("/r/") || startDate.toLocalDate().isBefore(LocalDate.now()))
                    ? RaceStatus.COMPLETED
                    : RaceStatus.UPCOMING;

            List<DiscoveredRace.DiscoveredDistance> distances = parseDistances(body, surface);
            if (distances.isEmpty()) {
                distances = List.of(new DiscoveredRace.DiscoveredDistance(
                        "10 km", new BigDecimal("10.00"), surface == RaceSurface.TRAIL ? 350 : 50, null, null
                ));
            }

            String urlSlug = eventUrl.substring(eventUrl.lastIndexOf('/') + 1);
            String slug = BulgarianTransliterator.toSlug("ts-" + urlSlug);

            races.add(new DiscoveredRace(
                    slug,
                    title,
                    city.isBlank() ? "Bulgaria" : city,
                    city.isBlank() ? null : city,
                    startDate,
                    surface,
                    status,
                    organizer.isBlank() ? "Tracksport.Live" : organizer,
                    eventUrl,
                    eventUrl,
                    eventUrl,
                    distances
            ));
        }
        return races;
    }

    private DiscoveredRace enrichWithResultRoutes(DiscoveredRace race) {
        String eventResultsHtml = fetchHtml(race.websiteUrl());
        if (eventResultsHtml == null) {
            return race;
        }

        Map<String, DiscoveredRace.DiscoveredDistance> routeDistances = new LinkedHashMap<>();
        Matcher rm = ROUTE_LINK_PATTERN.matcher(eventResultsHtml);
        while (rm.find() && routeDistances.size() < 4) {
            String routeUrl = rm.group(1).trim();
            String routeSlug = rm.group(2).toLowerCase();
            if (ResultSanityValidator.isNonRunningRoute(routeSlug)) {
                continue;
            }
            Matcher kmMatcher = KM_NUMBER.matcher(routeSlug.replace('-', ' '));
            BigDecimal km = kmMatcher.find()
                    ? new BigDecimal(kmMatcher.group(1).replace(',', '.'))
                    : (race.distances().isEmpty() ? new BigDecimal("10.00") : race.distances().get(0).distanceKm());
            if (km.compareTo(BigDecimal.ZERO) <= 0) continue;

            String label = km.stripTrailingZeros().toPlainString() + " km";
            int estimatedElev = race.surface() == RaceSurface.TRAIL
                    ? (int) Math.round(km.doubleValue() * 35)
                    : race.surface() == RaceSurface.CROSS_COUNTRY
                        ? (int) Math.round(km.doubleValue() * 14)
                        : (int) Math.round(km.doubleValue() * 6);
            routeDistances.putIfAbsent(label, new DiscoveredRace.DiscoveredDistance(
                    label, km, estimatedElev, "tracksport-live", routeUrl
            ));
        }

        if (routeDistances.isEmpty()) {
            return race;
        }
        return new DiscoveredRace(
                race.slug(),
                race.name(),
                race.city(),
                race.region(),
                race.startDate(),
                race.surface(),
                RaceStatus.COMPLETED,
                race.organizerName(),
                race.websiteUrl(),
                race.registrationUrl(),
                race.timingSourceUrl(),
                new ArrayList<>(routeDistances.values())
        );
    }

    private boolean isRunningEvent(String title) {
        return !ResultSanityValidator.hasNonRunningSportKeyword(title);
    }

    private List<DiscoveredRace.DiscoveredDistance> parseDistances(String cardBody, RaceSurface surface) {
        Map<String, DiscoveredRace.DiscoveredDistance> unique = new LinkedHashMap<>();
        Matcher m = ROUTE_BADGE_PATTERN.matcher(cardBody);
        while (m.find()) {
            String badge = clean(m.group(1));
            if (ResultSanityValidator.isNonRunningRoute(badge)) {
                continue;
            }
            Matcher kmMatcher = KM_NUMBER.matcher(badge);
            if (kmMatcher.find()) {
                BigDecimal km = new BigDecimal(kmMatcher.group(1).replace(',', '.'));
                if (km.compareTo(BigDecimal.ZERO) <= 0) continue;
                String label = km.stripTrailingZeros().toPlainString() + " km";
                int estimatedElev = surface == RaceSurface.TRAIL
                        ? (int) Math.round(km.doubleValue() * 35)
                        : surface == RaceSurface.CROSS_COUNTRY
                            ? (int) Math.round(km.doubleValue() * 14)
                            : (int) Math.round(km.doubleValue() * 6);
                unique.putIfAbsent(label, new DiscoveredRace.DiscoveredDistance(label, km, estimatedElev, null, null));
            }
        }
        return new ArrayList<>(unique.values());
    }

    private RaceSurface detectSurface(String text) {
        String lower = text.toLowerCase();
        if (lower.contains("крос") || lower.contains("cross country") || lower.contains("cross-country")) {
            return RaceSurface.CROSS_COUNTRY;
        }
        if (lower.contains("писта") || lower.contains("стадион") || lower.contains("track")) {
            return RaceSurface.TRACK;
        }
        if (lower.contains("trail") || lower.contains("трейл") || lower.contains("ultra")
                || lower.contains("ултра") || lower.contains("планин") || lower.contains("hill")
                || lower.contains("mountain") || lower.contains("epic") || lower.contains("backyard")) {
            return RaceSurface.TRAIL;
        }
        return RaceSurface.ROAD;
    }

    private String extractCity(String location) {
        if (location == null || location.isBlank()) return "Bulgaria";
        String firstPart = location.split(",")[0].trim();
        return firstPart.replaceFirst("^(?i)(гр\\.|с\\.)\\s*", "").trim();
    }

    private OffsetDateTime parseDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            Matcher dm = SINGLE_DATE_PATTERN.matcher(raw.trim());
            if (!dm.find()) return null;
            LocalDate date = LocalDate.parse(dm.group(1), EN_DATE);
            return OffsetDateTime.of(date, LocalTime.of(9, 0), ZoneOffset.ofHours(2));
        } catch (Exception ex) {
            return null;
        }
    }

    private String extractGroup(String text, Pattern pattern) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1) : "";
    }

    private String clean(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]+>", " ")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace("&#39;", "'")
                .replaceAll("\\s+", " ")
                .trim();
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
            log.warn("Failed fetching Tracksport calendar {}: {}", url, ex.getMessage());
            return null;
        }
    }
}
