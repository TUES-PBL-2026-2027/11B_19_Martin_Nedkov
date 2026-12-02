package bg.runscore.service;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.domain.strava.StravaClaimMatcher;
import bg.runscore.domain.strava.StravaClaimMatcher.StravaActivitySample;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.StravaStatusDto;
import bg.runscore.dto.StravaSyncResponse;
import bg.runscore.repository.PersonalRecordRepository;
import bg.runscore.repository.RunnerRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Strava OAuth2, GPS-based profile claim verification, and GPS-verified PR sync service.
 * Only imports GPS-recorded running activities (rejects Strava manual entries)
 * and links each verified PR to its public Strava activity URL.
 */
@Service
public class StravaService {

    private static final Logger log = LoggerFactory.getLogger(StravaService.class);

    private record DistanceBucket(String label, BigDecimal nominalKm, double minMeters, double maxMeters) {
    }

    private static final List<DistanceBucket> STANDARD_BUCKETS = List.of(
            new DistanceBucket("5 km", new BigDecimal("5.00"), 4850, 5350),
            new DistanceBucket("10 km", new BigDecimal("10.00"), 9750, 10450),
            new DistanceBucket("21.1 km", new BigDecimal("21.10"), 20800, 21700),
            new DistanceBucket("42.2 km", new BigDecimal("42.20"), 41800, 43200)
    );

    private final RunnerRepository runnerRepository;
    private final PersonalRecordRepository personalRecordRepository;
    private final JwtTokenService jwtTokenService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final String frontendUrl;

    public StravaService(
            RunnerRepository runnerRepository,
            PersonalRecordRepository personalRecordRepository,
            JwtTokenService jwtTokenService,
            ObjectMapper objectMapper,
            @Value("${app.strava.client-id:}") String clientId,
            @Value("${app.strava.client-secret:}") String clientSecret,
            @Value("${app.strava.redirect-uri:http://localhost:8085/api/strava/callback}") String redirectUri,
            @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl
    ) {
        this.runnerRepository = runnerRepository;
        this.personalRecordRepository = personalRecordRepository;
        this.jwtTokenService = jwtTokenService;
        this.objectMapper = objectMapper;
        this.clientId = clientId == null ? "" : clientId.trim();
        this.clientSecret = clientSecret == null ? "" : clientSecret.trim();
        this.redirectUri = redirectUri;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public boolean isConfigured() {
        return !clientId.isEmpty() && !clientSecret.isEmpty();
    }

    public StravaStatusDto getStatus() {
        return new StravaStatusDto(
                isConfigured(),
                isConfigured() ? "/api/strava/connect/{slug}" : null
        );
    }

    public String buildAuthorizeUrl(String runnerSlug, AuthenticatedUser actor) {
        requireConfigured();
        Runner runner = runnerRepository.findBySlug(runnerSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + runnerSlug));
        if (!runner.isOwnedBy(actor.userId())) {
            throw new ForbiddenException("Only the profile owner can connect Strava to this profile");
        }

        String signedState = jwtTokenService.issueStravaState("connect", runnerSlug, actor.userId());
        return buildOAuthUrl(signedState);
    }

    public String buildClaimAuthorizeUrl(String runnerSlug, AuthenticatedUser actor) {
        requireConfigured();
        Runner runner = runnerRepository.findBySlug(runnerSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + runnerSlug));
        if (runner.isClaimed()) {
            throw new ForbiddenException("This runner profile has already been claimed");
        }
        if (runnerRepository.findByUserId(actor.userId()).isPresent()) {
            throw new IllegalArgumentException("Your account is already linked to a runner profile");
        }

        String signedState = jwtTokenService.issueStravaState("claim", runnerSlug, actor.userId());
        return buildOAuthUrl(signedState);
    }

    public String handleOAuthCallback(String code, String stateToken, String error) {
        JwtTokenService.StravaOAuthState oauthState;
        try {
            oauthState = jwtTokenService.verifyStravaState(stateToken);
        } catch (Exception ex) {
            log.warn("Invalid Strava OAuth state: {}", ex.getMessage());
            return frontendUrl + "/runners?strava=error";
        }

        String runnerSlug = oauthState.runnerSlug();
        if (error != null && !error.isBlank()) {
            return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=cancelled";
        }
        if (!isConfigured() || code == null || code.isBlank()) {
            return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=not_configured";
        }

        try {
            Runner runner = runnerRepository.findBySlug(runnerSlug)
                    .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + runnerSlug));

            String form = "client_id=" + encode(clientId)
                    + "&client_secret=" + encode(clientSecret)
                    + "&code=" + encode(code)
                    + "&grant_type=authorization_code";

            JsonNode tokenResponse = postForm("https://www.strava.com/oauth/token", form);
            JsonNode athleteNode = tokenResponse.path("athlete");
            long athleteId = athleteNode.path("id").asLong();
            String firstName = athleteNode.path("firstname").asText("");
            String lastName = athleteNode.path("lastname").asText("");
            String accessToken = tokenResponse.path("access_token").asText();
            String refreshToken = tokenResponse.path("refresh_token").asText();
            long expiresAtEpoch = tokenResponse.path("expires_at").asLong();
            OffsetDateTime expiresAt = OffsetDateTime.ofInstant(Instant.ofEpochSecond(expiresAtEpoch), ZoneOffset.UTC);

            if ("claim".equals(oauthState.mode())) {
                if (runner.isClaimed() || runnerRepository.findByUserId(oauthState.userId()).isPresent()) {
                    return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=already_claimed";
                }

                JsonNode activities = fetchActivities(accessToken);
                List<StravaActivitySample> samples = toActivitySamples(activities);
                List<RunnerHistoryDto> history = runnerRepository.findRaceHistory(runner.getId());

                boolean verified = history.isEmpty()
                        ? StravaClaimMatcher.matchesAthleteName(firstName, lastName, runner.getNormalizedName())
                        : StravaClaimMatcher.matchesRaceHistory(samples, history);

                if (!verified) {
                    return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=claim_mismatch";
                }

                boolean claimed = runnerRepository.claimRunner(runner.getId(), oauthState.userId());
                if (!claimed) {
                    return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=already_claimed";
                }

                runnerRepository.saveStravaTokens(runner.getId(), athleteId, accessToken, refreshToken, expiresAt);
                importVerifiedPrsFromActivities(runner, activities);
                return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=claimed";
            }

            if (!runner.isOwnedBy(oauthState.userId())) {
                return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=error";
            }

            runnerRepository.saveStravaTokens(runner.getId(), athleteId, accessToken, refreshToken, expiresAt);
            JsonNode activities = fetchActivities(accessToken);
            importVerifiedPrsFromActivities(runner, activities);
            return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=connected";
        } catch (Exception ex) {
            log.warn("Strava OAuth callback failed for {}: {}", runnerSlug, ex.getMessage());
            return frontendUrl + "/runners/" + encode(runnerSlug) + "?strava=error";
        }
    }

    public StravaSyncResponse syncVerifiedPrs(String runnerSlug, AuthenticatedUser actor) {
        requireConfigured();
        Runner runner = runnerRepository.findBySlug(runnerSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Runner not found: " + runnerSlug));
        if (!runner.isOwnedBy(actor.userId())) {
            throw new ForbiddenException("Only the profile owner can sync Strava activities");
        }

        RunnerRepository.StravaTokenRecord tokens = runnerRepository.findStravaTokens(runner.getId())
                .orElseThrow(() -> new IllegalStateException("Runner has not connected a Strava account yet."));
        String accessToken = ensureFreshAccessToken(runner, tokens);
        JsonNode activities = fetchActivities(accessToken);
        return importVerifiedPrsFromActivities(runner, activities);
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new IllegalStateException(
                    "Strava OAuth is not configured yet. Set STRAVA_CLIENT_ID and STRAVA_CLIENT_SECRET."
            );
        }
    }

    private String buildOAuthUrl(String signedState) {
        return "https://www.strava.com/oauth/authorize"
                + "?client_id=" + encode(clientId)
                + "&response_type=code"
                + "&redirect_uri=" + encode(redirectUri)
                + "&approval_prompt=auto"
                + "&scope=read,activity:read_all"
                + "&state=" + encode(signedState);
    }

    private JsonNode fetchActivities(String accessToken) {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://www.strava.com/api/v3/athlete/activities?per_page=100")
                )
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + accessToken)
                .GET()
                .build();

        JsonNode activities = sendJson(request);
        if (!activities.isArray()) {
            throw new IllegalStateException("Unexpected Strava activities response.");
        }
        return activities;
    }

    private List<StravaActivitySample> toActivitySamples(JsonNode activities) {
        List<StravaActivitySample> samples = new ArrayList<>();
        for (JsonNode act : activities) {
            String sportType = act.path("sport_type").asText(act.path("type").asText(""));
            boolean manual = act.path("manual").asBoolean(false);
            double distanceMeters = act.path("distance").asDouble(0);
            String startDateLocal = act.path("start_date_local").asText("");
            LocalDate date = null;
            if (startDateLocal.length() >= 10) {
                try {
                    date = LocalDate.parse(startDateLocal.substring(0, 10));
                } catch (Exception ignored) {
                    date = null;
                }
            }
            samples.add(new StravaActivitySample(sportType, manual, distanceMeters, date));
        }
        return samples;
    }

    private StravaSyncResponse importVerifiedPrsFromActivities(Runner runner, JsonNode activities) {
        String runnerSlug = runner.getSlug();

        // Keep the fastest GPS-recorded non-manual run per standard race distance
        Map<String, JsonNode> bestByBucket = new HashMap<>();
        int scanned = 0;

        for (JsonNode act : activities) {
            scanned++;
            String sportType = act.path("sport_type").asText(act.path("type").asText(""));
            boolean isRun = sportType.equalsIgnoreCase("Run") || sportType.equalsIgnoreCase("TrailRun");
            boolean isManual = act.path("manual").asBoolean(false);
            if (!isRun || isManual) {
                continue; // Anti-cheat: reject manually typed Strava entries
            }

            double distanceMeters = act.path("distance").asDouble(0);
            long elapsedSec = act.path("elapsed_time").asLong(0);
            if (elapsedSec <= 0) {
                continue;
            }

            for (DistanceBucket bucket : STANDARD_BUCKETS) {
                if (distanceMeters >= bucket.minMeters() && distanceMeters <= bucket.maxMeters()) {
                    JsonNode currentBest = bestByBucket.get(bucket.label());
                    if (currentBest == null || elapsedSec < currentBest.path("elapsed_time").asLong(Long.MAX_VALUE)) {
                        bestByBucket.put(bucket.label(), act);
                    }
                }
            }
        }

        int saved = 0;
        for (DistanceBucket bucket : STANDARD_BUCKETS) {
            JsonNode best = bestByBucket.get(bucket.label());
            if (best == null) {
                continue;
            }
            long activityId = best.path("id").asLong();
            long elapsedSec = best.path("elapsed_time").asLong();
            String name = best.path("name").asText("Strava Run");
            String startDateLocal = best.path("start_date_local").asText("");
            LocalDate achievedDate = startDateLocal.length() >= 10
                    ? LocalDate.parse(startDateLocal.substring(0, 10))
                    : LocalDate.now();

            personalRecordRepository.insertPersonalRecord(
                    runner.getId(),
                    bucket.label(),
                    bucket.nominalKm(),
                    elapsedSec * 1000L,
                    achievedDate,
                    name,
                    VerificationSource.STRAVA,
                    "https://www.strava.com/activities/" + activityId,
                    String.valueOf(activityId)
            );
            saved++;
        }

        return new StravaSyncResponse(
                runnerSlug,
                scanned,
                saved,
                "Scanned " + scanned + " Strava activities and verified " + saved + " GPS-recorded PRs."
        );
    }

    private String ensureFreshAccessToken(Runner runner, RunnerRepository.StravaTokenRecord tokens) {
        if (tokens.expiresAt() != null && tokens.expiresAt().isAfter(OffsetDateTime.now().plusMinutes(2))) {
            return tokens.accessToken();
        }
        String form = "client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&grant_type=refresh_token"
                + "&refresh_token=" + encode(tokens.refreshToken());

        JsonNode refreshed = postForm("https://www.strava.com/oauth/token", form);
        String newAccess = refreshed.path("access_token").asText();
        String newRefresh = refreshed.path("refresh_token").asText(tokens.refreshToken());
        long expiresAt = refreshed.path("expires_at").asLong();

        runnerRepository.saveStravaTokens(
                runner.getId(),
                tokens.stravaAthleteId(),
                newAccess,
                newRefresh,
                OffsetDateTime.ofInstant(Instant.ofEpochSecond(expiresAt), ZoneOffset.UTC)
        );
        return newAccess;
    }

    private JsonNode postForm(String url, String formBody) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(formBody))
                .build();
        return sendJson(request);
    }

    private JsonNode sendJson(HttpRequest request) {
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Strava API error (HTTP " + response.statusCode() + ")");
            }
            return objectMapper.readTree(response.body());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Strava request interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to contact Strava API: " + ex.getMessage(), ex);
        }
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
