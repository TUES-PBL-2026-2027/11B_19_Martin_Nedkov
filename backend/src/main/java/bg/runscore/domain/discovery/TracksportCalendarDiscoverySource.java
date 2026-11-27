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
            "<a[^>]+href=\"(https://tracksport\\.live/r/[^\"]+/route/([^\"]+))\"[^>]*>(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern KM_NUMBER = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s*(?:km|км|k|к)(?![a-zа-я0-9])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern METER_NUMBER = Pattern.compile(
            "(?<![a-zа-я0-9])(\\d{3,4})\\s*(?:m|м)(?![a-zа-я0-9])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern TIMED_HOURS_PATTERN = Pattern.compile(
            "(?:^|[^a-zа-я0-9])(6|12|24|48)\\s*(?:h|ч)(?:$|[^a-zа-я0-9])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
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
        int limit = Math.min(Math.max(yearsBack * 90, maxEvents * 7), 320);
        Map<String, DiscoveredRace> candidates = new LinkedHashMap<>();
        YearMonth current = YearMonth.now();

        List<String> monthUrls = new ArrayList<>();
        for (int offset = 0; offset >= -monthsBack; offset--) {
            YearMonth ym = current.plusMonths(offset);
            monthUrls.add("https://tracksport.live/events/" + ym.getYear() + "/" + ym.getMonthValue());
        }

        int batchSize = 8;
        for (int i = 0; i < monthUrls.size() && candidates.size() < limit; i += batchSize) {
            int end = Math.min(i + batchSize, monthUrls.size());
            List<String> slice = monthUrls.subList(i, end);
            List<java.util.concurrent.CompletableFuture<String>> futures = slice.stream()
                    .map(this::fetchHtmlAsync)
                    .toList();
            for (int j = 0; j < slice.size() && candidates.size() < limit; j++) {
                String html = futures.get(j).join();
                if (html == null) continue;
                for (DiscoveredRace race : parseCalendarPage(html)) {
                    if (race.status() == RaceStatus.COMPLETED && race.websiteUrl().contains("/r/")) {
                        candidates.putIfAbsent(race.slug(), race);
                    }
                    if (candidates.size() >= limit) break;
                }
            }
        }

        List<DiscoveredRace> candidateList = new ArrayList<>(candidates.values());
        List<DiscoveredRace> enriched = new ArrayList<>(candidateList.size());
        for (int i = 0; i < candidateList.size(); i += batchSize) {
            int end = Math.min(i + batchSize, candidateList.size());
            List<DiscoveredRace> slice = candidateList.subList(i, end);
            List<java.util.concurrent.CompletableFuture<String>> futures = slice.stream()
                    .map(r -> fetchHtmlAsync(r.websiteUrl()))
                    .toList();
            for (int j = 0; j < slice.size(); j++) {
                DiscoveredRace race = slice.get(j);
                String eventResultsHtml = futures.get(j).join();
                if (eventResultsHtml == null) {
                    enriched.add(race);
                    continue;
                }
                List<DiscoveredRace.DiscoveredDistance> parsed = parseResultRoutesHtml(race, eventResultsHtml);
                if (parsed.isEmpty()) {
                    enriched.add(race);
                } else {
                    enriched.add(new DiscoveredRace(
                            race.slug(), race.name(), race.city(), race.region(), race.startDate(),
                            race.surface(), RaceStatus.COMPLETED, race.organizerName(),
                            race.websiteUrl(), race.registrationUrl(), race.timingSourceUrl(), parsed
                    ));
                }
            }
        }
        return enriched;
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
            if (ResultSanityValidator.hasNonRunningSportKeyword(organizer)) continue;
            if (isCyclingClubOrganizer(organizer) && !ResultSanityValidator.hasExplicitRunningKeyword(title)) continue;
            String location = clean(extractGroup(body, LOCATION_PATTERN));
            String city = extractCity(location);
            RaceSurface surface = detectSurface(title + " " + organizer);
            RaceStatus status = (eventUrl.contains("/r/") || startDate.toLocalDate().isBefore(LocalDate.now()))
                    ? RaceStatus.COMPLETED
                    : RaceStatus.UPCOMING;

            List<DiscoveredRace.DiscoveredDistance> distances = parseDistances(body, surface, title);
            if (distances.isEmpty()) {
                DiscoveredRace.DiscoveredDistance timedFallback = buildTimedDistanceFromText(title, "", surface, null);
                if (timedFallback != null) {
                    distances = List.of(timedFallback);
                } else {
                    distances = List.of(new DiscoveredRace.DiscoveredDistance(
                            "10 km", new BigDecimal("10.00"), surface == RaceSurface.TRAIL ? 350 : 50, null, null
                    ));
                }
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
        List<DiscoveredRace.DiscoveredDistance> parsed = parseResultRoutesHtml(race, eventResultsHtml);
        if (parsed.isEmpty()) {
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
                parsed
        );
    }

    public List<DiscoveredRace.DiscoveredDistance> parseResultRoutesHtml(DiscoveredRace race, String eventResultsHtml) {
        // First collect the best human-readable anchor text per unique route URL (skipping "Покажи всички")
        Map<String, String> routeSlugByUrl = new LinkedHashMap<>();
        Map<String, String> routeTextByUrl = new LinkedHashMap<>();
        Matcher rm = ROUTE_LINK_PATTERN.matcher(eventResultsHtml);
        while (rm.find()) {
            String routeUrl = rm.group(1).trim();
            String routeSlug = rm.group(2).toLowerCase(Locale.ROOT);
            String anchorText = clean(rm.group(3));
            routeSlugByUrl.putIfAbsent(routeUrl, routeSlug);
            String existingText = routeTextByUrl.get(routeUrl);
            boolean isGeneric = anchorText.isBlank()
                    || anchorText.toLowerCase(Locale.ROOT).contains("покажи всички")
                    || anchorText.toLowerCase(Locale.ROOT).contains("show all");
            if (!isGeneric && shouldReplaceAnchorText(existingText, anchorText)) {
                routeTextByUrl.put(routeUrl, anchorText);
            }
        }

        Map<String, DiscoveredRace.DiscoveredDistance> routeDistances = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : routeSlugByUrl.entrySet()) {
            if (routeDistances.size() >= 6) break;
            String routeUrl = entry.getKey();
            String routeSlug = entry.getValue();
            String routeText = routeTextByUrl.getOrDefault(routeUrl, "");

            if (ResultSanityValidator.isNonRunningRoute(routeSlug)
                    || ResultSanityValidator.isNonRunningRoute(routeText)) {
                continue;
            }

            // First check for fixed-time (6h/12h/24h/48h) or Backyard Ultra endurance formats
            DiscoveredRace.DiscoveredDistance timedDist = buildTimedDistanceFromText(
                    routeText, routeSlug, race.surface(), routeUrl
            );
            if (timedDist == null && ResultSanityValidator.isTimedOrBackyardRace(race.name())
                    && extractKmFromLabel(routeText) == null
                    && extractKmFromLabel(routeSlug.replace('-', ' ')) == null) {
                timedDist = buildTimedDistanceFromText(race.name(), routeSlug, race.surface(), routeUrl);
            }
            if (timedDist != null) {
                routeDistances.putIfAbsent(timedDist.label(), timedDist);
                continue;
            }

            BigDecimal km = parseRouteDistanceKm(routeText, routeSlug, race);
            if (km == null || km.compareTo(new BigDecimal("0.4")) < 0 || km.compareTo(new BigDecimal("250")) > 0) {
                continue;
            }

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

        return new ArrayList<>(routeDistances.values());
    }

    private boolean shouldReplaceAnchorText(String existing, String candidate) {
        if (existing == null || existing.isBlank()) return true;
        boolean existingTrunc = existing.endsWith("...") || existing.endsWith("…");
        boolean candidateTrunc = candidate.endsWith("...") || candidate.endsWith("…");
        if (existingTrunc && !candidateTrunc) return true;
        if (!existingTrunc && candidateTrunc) return false;
        boolean existingHasKm = extractKmFromLabel(existing) != null;
        boolean candidateHasKm = extractKmFromLabel(candidate) != null;
        if (!existingHasKm && candidateHasKm) return true;
        if (existingHasKm && !candidateHasKm) return false;
        return candidate.length() > existing.length();
    }

    private BigDecimal parseRouteDistanceKm(String routeText, String routeSlug, DiscoveredRace race) {
        // 1. Always prefer the visible anchor text (e.g. "Полумаратон 21.1 km", "Маратон 42.2 км")
        BigDecimal fromText = extractKmFromLabel(routeText);
        if (fromText != null) {
            return fromText;
        }
        // 2. Fallback to URL slug, correcting Tracksport's dot-stripped decimal slugs (211-km -> 21.1, 422-km -> 42.2, 1055-km -> 10.55)
        String spacedSlug = routeSlug.replace('-', ' ');
        BigDecimal fromSlug = extractKmFromLabel(spacedSlug);
        if (fromSlug != null) {
            double val = fromSlug.doubleValue();
            if (val == 211.0) return new BigDecimal("21.1");
            if (val == 422.0) return new BigDecimal("42.2");
            if (val == 1055.0) return new BigDecimal("10.55");
            if (val == 1609.0) return new BigDecimal("1.61");
            if (val > 250.0) return null;
            return fromSlug;
        }
        // Do NOT silently invent "10 km" for timed/unknown routes with no distance in text or slug
        return null;
    }

    private BigDecimal extractKmFromLabel(String text) {
        if (text == null || text.isBlank()) return null;
        String lower = text.toLowerCase(Locale.ROOT);
        Matcher kmMatcher = KM_NUMBER.matcher(lower);
        if (kmMatcher.find()) {
            try {
                BigDecimal val = new BigDecimal(kmMatcher.group(1).replace(',', '.'));
                if (val.compareTo(BigDecimal.ZERO) > 0) return val;
            } catch (NumberFormatException ignored) {
                // try fallbacks
            }
        }
        if (lower.contains("четвърт маратон") || lower.contains("quarter marathon")) {
            return new BigDecimal("10.55");
        }
        if (lower.contains("полумаратон") || lower.contains("half marathon")) {
            return new BigDecimal("21.1");
        }
        if (lower.contains("маратон") || lower.contains("marathon")) {
            return new BigDecimal("42.2");
        }
        if (lower.contains("1 миля") || lower.contains("1 mile")) {
            return new BigDecimal("1.61");
        }
        Matcher mMatcher = METER_NUMBER.matcher(lower);
        if (mMatcher.find()) {
            try {
                double meters = Double.parseDouble(mMatcher.group(1));
                if (meters >= 400 && meters <= 10000) {
                    return BigDecimal.valueOf(Math.round(meters / 10.0) / 100.0);
                }
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private boolean isCyclingClubOrganizer(String organizer) {
        if (organizer == null || organizer.isBlank()) return false;
        String lower = organizer.toLowerCase(Locale.ROOT).trim();
        return lower.startsWith("кк ") || lower.startsWith("вк ") || lower.contains("колоездачен");
    }

    private boolean isRunningEvent(String title) {
        return !ResultSanityValidator.hasNonRunningSportKeyword(title);
    }

    private DiscoveredRace.DiscoveredDistance buildTimedDistanceFromText(
            String primaryText,
            String secondarySlug,
            RaceSurface surface,
            String routeUrl
    ) {
        String combined = (primaryText == null ? "" : primaryText) + " "
                + (secondarySlug == null ? "" : secondarySlug.replace('-', ' '));
        String lower = combined.toLowerCase(Locale.ROOT);
        if (ResultSanityValidator.isNonRunningRoute(combined)) {
            return null;
        }
        String providerKey = routeUrl != null ? "tracksport-live" : null;

        Matcher hm = TIMED_HOURS_PATTERN.matcher(lower);
        if (hm.find()) {
            int hours = Integer.parseInt(hm.group(1));
            String label = hours + "h Run";
            return new DiscoveredRace.DiscoveredDistance(
                    label,
                    new BigDecimal("1.00"),
                    0,
                    providerKey,
                    routeUrl,
                    RaceDistance.RANKING_DISTANCE,
                    hours * 60
            );
        }
        if (lower.contains("backyard") || lower.contains("last man standing")) {
            return new DiscoveredRace.DiscoveredDistance(
                    "Backyard Ultra",
                    new BigDecimal("6.71"),
                    surface == RaceSurface.TRAIL ? 120 : 20,
                    providerKey,
                    routeUrl,
                    RaceDistance.RANKING_DISTANCE,
                    null
            );
        }
        if (lower.contains("стената run") || lower.contains("stenata")) {
            return new DiscoveredRace.DiscoveredDistance(
                    "Endurance Laps",
                    new BigDecimal("1.00"),
                    0,
                    providerKey,
                    routeUrl,
                    RaceDistance.RANKING_DISTANCE,
                    null
            );
        }
        return null;
    }

    private List<DiscoveredRace.DiscoveredDistance> parseDistances(String cardBody, RaceSurface surface, String title) {
        Map<String, DiscoveredRace.DiscoveredDistance> unique = new LinkedHashMap<>();
        Matcher m = ROUTE_BADGE_PATTERN.matcher(cardBody);
        while (m.find()) {
            String badge = clean(m.group(1));
            if (ResultSanityValidator.isNonRunningRoute(badge)) {
                continue;
            }
            DiscoveredRace.DiscoveredDistance timed = buildTimedDistanceFromText(badge, "", surface, null);
            if (timed != null) {
                unique.putIfAbsent(timed.label(), timed);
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
        if (unique.isEmpty() && ResultSanityValidator.isTimedOrBackyardRace(title)) {
            DiscoveredRace.DiscoveredDistance timed = buildTimedDistanceFromText(title, "", surface, null);
            if (timed != null) {
                unique.put(timed.label(), timed);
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
                || lower.contains("mountain") || lower.contains("epic") || lower.contains("backyard")
                || lower.contains("vertical") || lower.contains("вертикал")
                || lower.contains("skyrun") || lower.contains("sky run") || lower.contains("sky race")
                || lower.contains("върхове") || lower.contains("връх") || lower.contains("баири")) {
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
}
