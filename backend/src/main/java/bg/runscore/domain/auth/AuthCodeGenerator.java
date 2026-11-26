package bg.runscore.domain.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Generates cryptographically secure 6-digit verification / password-reset codes
 * and hashes them with SHA-256 before storing or querying in PostgreSQL.
 */
public final class AuthCodeGenerator {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private AuthCodeGenerator() {
    }

    public static String generateSixDigitCode() {
        int number = SECURE_RANDOM.nextInt(1_000_000);
        return String.format("%06d", number);
    }

    public static String normalizeCode(String rawCode) {
        if (rawCode == null) {
            return "";
        }
        return rawCode.replaceAll("[^0-9]", "");
    }

    public static String hashCode(String tokenType, String normalizedCode) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((tokenType + ":" + normalizedCode).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
