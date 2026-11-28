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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Discovers Bulgaria's flagship major marathons (starting with Wizz Air Sofia Marathon 2026 & 2025
 * from https://sofiamarathon.bg) by extracting their embedded my.raceresult.com event IDs and
 * wiring every individual running distance (5 km, 10 km, 21.1 km, 42.2 km) to RaceResultFeedProvider.
 */
@Component
public class BulgarianMajorMarathonsDiscoverySource implements RaceDiscoverySource {

    private static final Logger log = LoggerFactory.getLogger(BulgarianMajorMarathonsDiscoverySource.class);

    private static final Pattern RRPUBLISH_ID_PATTERN = Pattern.compile(
            "new\\s+RRPublish\\s*\\([^,]+,\\s*(\\d{4,8})\\s*,",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern KM_PATTERN = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s*(?:km|км|k)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private record FlagshipEditionSpec(
            String canonicalSeriesName,
            int year,
            LocalDate eventDate,
            String city,
            String organizer,
            String resultsPageUrl,
            String fallbackRaceResultEventId,
            List<DiscoveredRace.DiscoveredDistance> staticDistances
    ) {
    }

    private static final List<FlagshipEditionSpec> FLAGSHIP_EDITIONS = List.of(
            new FlagshipEditionSpec(
                    "Wizz Air Sofia Marathon",
                    2026,
                    LocalDate.of(2026, 10, 11),
                    "Sofia",
                    "Sofia Marathon Association",
                    "https://sofiamarathon.bg/en/results/results-2026/",
                    "428663",
                    List.of()
            ),
            new FlagshipEditionSpec(
                    "Wizz Air Sofia Marathon",
                    2025,
                    LocalDate.of(2025, 10, 12),
                    "Sofia",
                    "Sofia Marathon Association",
                    "https://sofiamarathon.bg/en/results/results-2025/",
                    "366218",
                    List.of()
            ),
            new FlagshipEditionSpec(
                    "Wizz Air Sofia Marathon",
                    2024,
                    LocalDate.of(2024, 10, 13),
                    "Sofia",
                    "Sofia Marathon Association",
                    "https://sofiamarathon.bg/en/results/2024-2/",
                    null,
                    List.of(
                            new DiscoveredRace.DiscoveredDistance(
                                    "10 km", new BigDecimal("10.00"), 60, "pdf-url",
                                    "https://sofiamarathon.bg/wp-content/uploads/2025/02/2024-10k-male.pdf|https://sofiamarathon.bg/wp-content/uploads/2025/02/2024-10k-female-resultes.pdf"
                            ),
                            new DiscoveredRace.DiscoveredDistance(
                                    "21.1 km", new BigDecimal("21.10"), 127, "pdf-url",
                                    "https://sofiamarathon.bg/wp-content/uploads/2025/02/2024-half-male.pdf|https://sofiamarathon.bg/wp-content/uploads/2025/02/2024-halfm-female-results.pdf"
                            ),
                            new DiscoveredRace.DiscoveredDistance(
                                    "42.2 km", new BigDecimal("42.20"), 253, "pdf-url",
                                    "https://sofiamarathon.bg/wp-content/uploads/2025/02/2024-results-male.pdf|https://sofiamarathon.bg/wp-content/uploads/2025/02/2024-female-results.pdf"
                            )
                    )
            ),
            new FlagshipEditionSpec(
                    "Wizz Air Sofia Marathon",
                    2023,
                    LocalDate.of(2023, 10, 8),
                    "Sofia",
                    "Sofia Marathon Association",
                    "https://sofiamarathon.bg/en/results/2023-2/",
                    null,
                    List.of(
                            new DiscoveredRace.DiscoveredDistance(
                                    "10 km", new BigDecimal("10.00"), 60, "pdf-url",
                                    "https://sofiamarathon.bg/wp-content/uploads/2025/02/10k-finisher_list-male.pdf"
                            ),
                            new DiscoveredRace.DiscoveredDistance(
                                    "21.1 km", new BigDecimal("21.10"), 127, "pdf-url",
                                    "https://sofiamarathon.bg/wp-content/uploads/2025/02/2023-half-finisher__list-male.pdf|https://sofiamarathon.bg/wp-content/uploads/2025/02/half-finisher__list-female.csv-half-finisher__list-female.csv.pdf"
                            ),
                            new DiscoveredRace.DiscoveredDistance(
                                    "42.2 km", new BigDecimal("42.20"), 253, "pdf-url",
                                    "https://sofiamarathon.bg/wp-content/uploads/2025/02/2023-marathon-finisher_list-male.pdf|https://sofiamarathon.bg/wp-content/uploads/2025/02/2023-finisher-list-female-1.pdf"
                            )
                    )
            )
    );

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public BulgarianMajorMarathonsDiscoverySource(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getSourceKey() {
        return "bg-major-marathons";
    }

    @Override
    public String getDisplayName() {
        return "Bulgarian Flagship Marathons (Sofia Marathon 2023–2026)";
    }

    @Override
    public List<DiscoveredRace> discoverRaces(int maxEvents) {
        return discoverFromSpecs(LocalDate.now().getYear() - 1);
    }

    @Override
    public List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        int minYear = LocalDate.now().getYear() - Math.min(Math.max(yearsBack, 1), 5);
        return discoverFromSpecs(minYear);
    }

    private List<DiscoveredRace> discoverFromSpecs(int minYear) {
        List<DiscoveredRace> discovered = new ArrayList<>();
        for (FlagshipEditionSpec spec : FLAGSHIP_EDITIONS) {
            if (spec.year() < minYear) continue;
            try {
                DiscoveredRace race = resolveEdition(spec);
                if (race != null) {
                    discovered.add(race);
                }
            } catch (Exception ex) {
                log.warn("Failed resolving flagship marathon {} {}: {}",
                        spec.canonicalSeriesName(), spec.year(), ex.getMessage());
            }
        }
        return discovered;
    }

    private DiscoveredRace resolveEdition(FlagshipEditionSpec spec) {
        List<DiscoveredRace.DiscoveredDistance> distances;
        String timingUrl;

        if (spec.staticDistances() != null && !spec.staticDistances().isEmpty()) {
            distances = spec.staticDistances();
            timingUrl = spec.resultsPageUrl();
        } else {
            String eventId = null;
            String pageHtml = fetch(spec.resultsPageUrl());
            if (pageHtml != null) {
                Matcher m = RRPUBLISH_ID_PATTERN.matcher(pageHtml);
                if (m.find()) {
                    eventId = m.group(1);
                }
            }
            if (eventId == null || eventId.isBlank()) {
                eventId = spec.fallbackRaceResultEventId();
            }
            if (eventId == null || eventId.isBlank()) {
                return null;
            }
            distances = fetchContests(eventId);
            if (distances.isEmpty()) {
                return null;
            }
            timingUrl = "https://my.raceresult.com/" + eventId + "/results";
        }

        String raceName = spec.canonicalSeriesName() + " " + spec.year();
        String slug = BulgarianTransliterator.toSlug("bgmajor-" + raceName);
        OffsetDateTime startDate = OffsetDateTime.of(spec.eventDate(), LocalTime.of(9, 0), ZoneOffset.ofHours(3));
        RaceStatus status = spec.eventDate().isAfter(LocalDate.now()) ? RaceStatus.UPCOMING : RaceStatus.COMPLETED;

        return new DiscoveredRace(
                slug,
                raceName,
                spec.city(),
                spec.city().equals("Sofia") ? "Sofia-grad" : spec.city(),
                startDate,
                RaceSurface.ROAD,
                status,
                spec.organizer(),
                spec.resultsPageUrl(),
                spec.resultsPageUrl(),
                timingUrl,
                distances
        );
    }

    private List<DiscoveredRace.DiscoveredDistance> fetchContests(String eventId) {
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
            Iterator<Map.Entry<String, JsonNode>> fields = contests.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String contestId = entry.getKey();
                String label = entry.getValue().asText("").trim();
                if (label.isBlank() || ResultSanityValidator.isNonRunningRoute(label)) {
                    continue;
                }
                BigDecimal km = parseDistanceKm(label);
                if (km == null || km.compareTo(BigDecimal.ONE) < 0) {
                    continue;
                }
                String cleanLabel = km.stripTrailingZeros().toPlainString() + " km";
                int elev = (int) Math.round(km.doubleValue() * 6);
                String feedUrl = "https://my.raceresult.com/" + eventId + "/results#contest=" + contestId;
                byLabel.putIfAbsent(cleanLabel, new DiscoveredRace.DiscoveredDistance(
                        cleanLabel, km, elev, "my-raceresult", feedUrl
                ));
            }
            return new ArrayList<>(byLabel.values());
        } catch (Exception ex) {
            log.warn("Could not parse RaceResult contests for {}: {}", eventId, ex.getMessage());
            return List.of();
        }
    }

    private BigDecimal parseDistanceKm(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("half marathon") || lower.contains("полумаратон")) {
            return new BigDecimal("21.10");
        }
        if (lower.contains("marathon") || lower.contains("маратон")) {
            return new BigDecimal("42.20");
        }
        Matcher m = KM_PATTERN.matcher(lower);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(',', '.'));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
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
