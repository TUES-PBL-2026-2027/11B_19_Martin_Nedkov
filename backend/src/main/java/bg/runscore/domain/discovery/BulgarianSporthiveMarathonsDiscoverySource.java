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
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Discovers Bulgaria's MYLAPS Sporthive major road marathons (Marathon Varna,
 * Marathon Stara Zagora, DZI Marathon Burgas) across 2024–2026 by crawling their
 * official results pages for Sporthive event IDs and querying the official public
 * {@code eventresults-api.speedhive.com/sporthive/events/{id}} JSON API.
 * Strictly running-only (skips relays / non-running categories).
 */
@Component
public class BulgarianSporthiveMarathonsDiscoverySource implements RaceDiscoverySource {

    private static final Logger log = LoggerFactory.getLogger(BulgarianSporthiveMarathonsDiscoverySource.class);

    private static final String SPORTHIVE_EVENT_API = "https://eventresults-api.speedhive.com/sporthive/events/";
    private static final String SPORTHIVE_RACE_API = "https://eventresults-api.speedhive.com/sporthive/races/";

    private static final Pattern SPORTHIVE_EVENT_ID = Pattern.compile(
            "sporthive\\.com/events/(?:s/)?([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|\\d{15,22})",
            Pattern.CASE_INSENSITIVE
    );

    private record MarathonPortal(
            String city,
            String organizer,
            String resultsPageUrl,
            List<String> knownEventIds
    ) {
    }

    private static final List<MarathonPortal> PORTALS = List.of(
            new MarathonPortal(
                    "Varna",
                    "Marathon Varna",
                    "https://marathonvarna42km.com/bg/rezultati",
                    List.of(
                            "e73bc2fb-4882-4e0c-83c4-5eead295bae5", // 2026
                            "7326671902941423616",                  // 2025
                            "7194628480650427392",                  // 2024
                            "7063159394673229824",                  // 2023
                            "6926838184953278464"                   // 2022
                    )
            ),
            new MarathonPortal(
                    "Stara Zagora",
                    "Marathon Stara Zagora",
                    "https://marathonstarazagora.com/results.html",
                    List.of(
                            "4ec946ec-83e4-4dc0-9874-78a53245095b", // 2026
                            "7311080089314131968",                  // 2025
                            "7178463671387753472",                  // 2024
                            "7050422261192425984",                  // 2023
                            "6915225538475557376"                   // 2022
                    )
            ),
            new MarathonPortal(
                    "Burgas",
                    "DZI Marathon Burgas",
                    "https://burgasmarathon.bg/",
                    List.of(
                            "2cf52b6f-6a05-4e21-9d53-b7d9f5829af8"  // 2026
                    )
            )
    );

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public BulgarianSporthiveMarathonsDiscoverySource(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getSourceKey() {
        return "bg-sporthive-marathons";
    }

    @Override
    public String getDisplayName() {
        return "Bulgarian MYLAPS Marathons (Varna, Stara Zagora, Burgas)";
    }

    @Override
    public List<DiscoveredRace> discoverRaces(int maxEvents) {
        int minYear = LocalDate.now().getYear() - 1;
        return discoverFromPortals(minYear, Math.min(Math.max(maxEvents, 8), 20));
    }

    @Override
    public List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        int minYear = LocalDate.now().getYear() - Math.min(Math.max(yearsBack, 1), 5);
        return discoverFromPortals(minYear, 40);
    }

    private List<DiscoveredRace> discoverFromPortals(int minYear, int limit) {
        List<DiscoveredRace> races = new ArrayList<>();
        Set<String> seenEventIds = new LinkedHashSet<>();

        for (MarathonPortal portal : PORTALS) {
            Set<String> eventIds = new LinkedHashSet<>();
            String pageHtml = fetch(portal.resultsPageUrl());
            if (pageHtml != null) {
                Matcher m = SPORTHIVE_EVENT_ID.matcher(pageHtml);
                while (m.find()) {
                    eventIds.add(m.group(1).trim());
                }
            }
            eventIds.addAll(portal.knownEventIds());

            for (String eventId : eventIds) {
                if (races.size() >= limit) break;
                if (!seenEventIds.add(eventId)) continue;
                try {
                    DiscoveredRace race = resolveSporthiveEvent(eventId, portal, minYear);
                    if (race != null) {
                        races.add(race);
                    }
                } catch (Exception ex) {
                    log.warn("Failed resolving MYLAPS Sporthive event {}: {}", eventId, ex.getMessage());
                }
            }
        }
        return races;
    }

    public DiscoveredRace resolveSporthiveEvent(String eventId, MarathonPortal portal, int minYear) throws IOException {
        String eventJson = fetch(SPORTHIVE_EVENT_API + eventId);
        if (eventJson == null || eventJson.isBlank()) {
            return null;
        }
        String racesJson = fetch(SPORTHIVE_EVENT_API + eventId + "/races");
        if (racesJson == null || racesJson.isBlank()) {
            return null;
        }
        return parseSporthiveEventJson(eventId, eventJson, racesJson, portal.city(), portal.organizer(), portal.resultsPageUrl(), minYear);
    }

    public DiscoveredRace parseSporthiveEventJson(
            String eventId,
            String eventJson,
            String racesJson,
            String defaultCity,
            String organizer,
            String websiteUrl,
            int minYear
    ) throws IOException {
        JsonNode eventNode = objectMapper.readTree(eventJson);
        String eventName = eventNode.path("eventName").asText("").replace('_', ' ').replaceAll("\\s+", " ").trim();
        if (eventName.isBlank() || ResultSanityValidator.hasNonRunningSportKeyword(eventName)) {
            return null;
        }

        OffsetDateTime startDate = parseEventDate(eventNode.path("date").asText(""));
        if (startDate == null || startDate.getYear() < minYear) {
            return null;
        }
        if (!eventName.matches(".*\\b(19|20)\\d{2}\\b.*")) {
            eventName = eventName + " " + startDate.getYear();
        }

        JsonNode racesArr = objectMapper.readTree(racesJson);
        if (!racesArr.isArray() || racesArr.isEmpty()) {
            return null;
        }

        Map<String, DiscoveredRace.DiscoveredDistance> byLabel = new LinkedHashMap<>();
        for (JsonNode r : racesArr) {
            String raceId = r.path("id").asText("").trim();
            String raceName = r.path("raceName").asText("").trim();
            int meters = r.path("distanceInMeter").asInt(0);
            int count = r.path("classificationsCount").asInt(0);
            if (raceId.isEmpty() || count == 0) continue;
            if (ResultSanityValidator.isNonRunningRoute(raceName)) continue;

            BigDecimal km = meters >= 1000
                    ? BigDecimal.valueOf(meters).divide(BigDecimal.valueOf(1000), 1, RoundingMode.HALF_UP)
                    : inferDistanceFromName(raceName);
            if (km == null || km.compareTo(new BigDecimal("1.5")) < 0) {
                continue;
            }
            // Normalize classic marathon/half labels cleanly (42.2 km, 21.1 km)
            if (km.doubleValue() >= 42.0 && km.doubleValue() <= 42.4) km = new BigDecimal("42.2");
            if (km.doubleValue() >= 21.0 && km.doubleValue() <= 21.3) km = new BigDecimal("21.1");

            String label = km.stripTrailingZeros().toPlainString() + " km";
            int elev = (int) Math.round(km.doubleValue() * 6);
            String feedUrl = SPORTHIVE_RACE_API + raceId + "/participants";

            byLabel.putIfAbsent(label, new DiscoveredRace.DiscoveredDistance(
                    label, km, elev, "mylaps-sporthive", feedUrl
            ));
        }

        if (byLabel.isEmpty()) {
            return null;
        }

        String city = eventNode.path("location").asText("").trim();
        if (city.isBlank()) city = defaultCity;
        RaceStatus status = startDate.toLocalDate().isAfter(LocalDate.now())
                ? RaceStatus.UPCOMING
                : RaceStatus.COMPLETED;

        String slug = BulgarianTransliterator.toSlug("sh-" + eventName);
        return new DiscoveredRace(
                slug,
                eventName,
                city,
                city,
                startDate,
                RaceSurface.ROAD,
                status,
                organizer,
                websiteUrl,
                websiteUrl,
                SPORTHIVE_EVENT_API + eventId,
                new ArrayList<>(byLabel.values())
        );
    }

    private BigDecimal inferDistanceFromName(String raceName) {
        String lower = raceName.toLowerCase(Locale.ROOT);
        if (lower.contains("half") || lower.contains("21")) return new BigDecimal("21.1");
        if (lower.contains("marathon") || lower.contains("42")) return new BigDecimal("42.2");
        if (lower.contains("10.5")) return new BigDecimal("10.5");
        if (lower.contains("10")) return new BigDecimal("10.0");
        if (lower.contains("5")) return new BigDecimal("5.0");
        return null;
    }

    private OffsetDateTime parseEventDate(String iso) {
        if (iso == null || iso.isBlank()) return null;
        try {
            if (iso.length() >= 19) {
                LocalDateTime ldt = LocalDateTime.parse(iso.substring(0, 19));
                return ldt.atOffset(ZoneOffset.ofHours(3));
            }
            return LocalDate.parse(iso.substring(0, 10)).atTime(LocalTime.of(9, 0)).atOffset(ZoneOffset.ofHours(3));
        } catch (Exception ex) {
            return null;
        }
    }

    private String fetch(String url) {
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
            log.warn("Failed fetching {}: {}", url, ex.getMessage());
            return null;
        }
    }
}
