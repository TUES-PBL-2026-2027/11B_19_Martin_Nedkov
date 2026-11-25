package bg.runscore.domain.auth;

import bg.runscore.service.ForbiddenException;
import bg.runscore.service.UnauthorizedException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Stateless HMAC-SHA256 JWT issuer and verifier.
 */
@Component
public class JwtTokenService {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final Base64.Encoder B64_URL_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_URL_DEC = Base64.getUrlDecoder();

    private final ObjectMapper objectMapper;
    private final byte[] secretBytes;
    private final long ttlHours;

    public JwtTokenService(
            ObjectMapper objectMapper,
            @Value("${app.auth.jwt-secret}") String jwtSecret,
            @Value("${app.auth.token-ttl-hours:168}") long ttlHours
    ) {
        this.objectMapper = objectMapper;
        this.secretBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        this.ttlHours = ttlHours;
    }

    public String issueToken(AuthenticatedUser user) {
        try {
            Instant now = Instant.now();
            Instant exp = now.plus(ttlHours, ChronoUnit.HOURS);

            String headerJson = objectMapper.writeValueAsString(Map.of("alg", "HS256", "typ", "JWT"));

            Map<String, Object> claims = new LinkedHashMap<>();
            claims.put("sub", user.userId().toString());
            claims.put("email", user.email());
            claims.put("name", user.displayName());
            claims.put("role", user.role());
            claims.put("iat", now.getEpochSecond());
            claims.put("exp", exp.getEpochSecond());
            String payloadJson = objectMapper.writeValueAsString(claims);

            String headerB64 = B64_URL_ENC.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
            String payloadB64 = B64_URL_ENC.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            String signingInput = headerB64 + "." + payloadB64;
            String signatureB64 = B64_URL_ENC.encodeToString(sign(signingInput));
            return signingInput + "." + signatureB64;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to issue JWT token", ex);
        }
    }

    public AuthenticatedUser verifyToken(String token) {
        if (token == null || token.isBlank()) {
            throw new UnauthorizedException("Authentication token is required");
        }
        String[] parts = token.trim().split("\\.");
        if (parts.length != 3) {
            throw new UnauthorizedException("Invalid authentication token");
        }

        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSig = sign(signingInput);
        byte[] actualSig;
        try {
            actualSig = B64_URL_DEC.decode(parts[2]);
        } catch (IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid token signature encoding");
        }
        if (!MessageDigest.isEqual(expectedSig, actualSig)) {
            throw new UnauthorizedException("Invalid token signature");
        }

        try {
            String payloadJson = new String(B64_URL_DEC.decode(parts[1]), StandardCharsets.UTF_8);
            JsonNode claims = objectMapper.readTree(payloadJson);
            long exp = claims.path("exp").asLong(0);
            if (exp <= Instant.now().getEpochSecond()) {
                throw new UnauthorizedException("Session expired — please sign in again");
            }
            UUID userId = UUID.fromString(claims.path("sub").asText());
            String email = claims.path("email").asText();
            String name = claims.path("name").asText();
            String role = claims.path("role").asText("runner");
            return new AuthenticatedUser(userId, email, name, role);
        } catch (UnauthorizedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new UnauthorizedException("Malformed authentication token");
        }
    }

    public AuthenticatedUser requireBearer(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.isBlank()) {
            throw new UnauthorizedException("Please sign in to perform this action");
        }
        if (!authorizationHeader.startsWith("Bearer ")) {
            throw new UnauthorizedException("Invalid Authorization header");
        }
        return verifyToken(authorizationHeader.substring(7));
    }

    public AuthenticatedUser requireOrganizerOrAdmin(String authorizationHeader) {
        AuthenticatedUser user = requireBearer(authorizationHeader);
        String role = user.role() == null ? "" : user.role().trim().toLowerCase();
        if (!"admin".equals(role) && !"organizer".equals(role)) {
            throw new ForbiddenException("Organizer or admin role required");
        }
        return user;
    }

    public record StravaOAuthState(String mode, String runnerSlug, UUID userId) {
    }

    public String issueStravaState(String mode, String runnerSlug, UUID userId) {
        try {
            Instant now = Instant.now();
            Instant exp = now.plus(15, ChronoUnit.MINUTES);

            String headerJson = objectMapper.writeValueAsString(Map.of("alg", "HS256", "typ", "JWT"));
            Map<String, Object> claims = new LinkedHashMap<>();
            claims.put("purpose", "strava_oauth");
            claims.put("mode", mode);
            claims.put("slug", runnerSlug);
            claims.put("sub", userId.toString());
            claims.put("iat", now.getEpochSecond());
            claims.put("exp", exp.getEpochSecond());
            String payloadJson = objectMapper.writeValueAsString(claims);

            String headerB64 = B64_URL_ENC.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
            String payloadB64 = B64_URL_ENC.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            String signingInput = headerB64 + "." + payloadB64;
            String signatureB64 = B64_URL_ENC.encodeToString(sign(signingInput));
            return signingInput + "." + signatureB64;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to issue Strava OAuth state", ex);
        }
    }

    public StravaOAuthState verifyStravaState(String stateToken) {
        if (stateToken == null || stateToken.isBlank()) {
            throw new UnauthorizedException("Missing OAuth state token");
        }
        String[] parts = stateToken.trim().split("\\.");
        if (parts.length != 3) {
            throw new UnauthorizedException("Invalid OAuth state token");
        }
        byte[] expectedSig = sign(parts[0] + "." + parts[1]);
        byte[] actualSig;
        try {
            actualSig = B64_URL_DEC.decode(parts[2]);
        } catch (IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid OAuth state signature");
        }
        if (!MessageDigest.isEqual(expectedSig, actualSig)) {
            throw new UnauthorizedException("Tampered OAuth state token");
        }
        try {
            String payloadJson = new String(B64_URL_DEC.decode(parts[1]), StandardCharsets.UTF_8);
            JsonNode claims = objectMapper.readTree(payloadJson);
            if (!"strava_oauth".equals(claims.path("purpose").asText())) {
                throw new UnauthorizedException("Invalid OAuth state purpose");
            }
            if (claims.path("exp").asLong(0) <= Instant.now().getEpochSecond()) {
                throw new UnauthorizedException("Strava verification link expired — please try again");
            }
            String mode = claims.path("mode").asText("connect");
            String slug = claims.path("slug").asText("");
            UUID userId = UUID.fromString(claims.path("sub").asText());
            if (slug.isBlank()) {
                throw new UnauthorizedException("Invalid runner slug in OAuth state");
            }
            return new StravaOAuthState(mode, slug, userId);
        } catch (UnauthorizedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new UnauthorizedException("Malformed Strava OAuth state");
        }
    }

    public Optional<AuthenticatedUser> parseOptionalBearer(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.isBlank() || !authorizationHeader.startsWith("Bearer ")) {
            return Optional.empty();
        }
        return Optional.of(verifyToken(authorizationHeader.substring(7)));
    }

    private byte[] sign(String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALG));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("JWT signing failed", ex);
        }
    }
}
