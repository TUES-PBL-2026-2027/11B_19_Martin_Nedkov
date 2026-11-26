package bg.runscore.domain;

import bg.runscore.domain.auth.AuthCodeGenerator;
import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.domain.auth.PasswordHasher;
import bg.runscore.service.ForbiddenException;
import bg.runscore.service.UnauthorizedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthSecurityTest {

    @Test
    void passwordHasherGeneratesSaltedHashesAndVerifiesCorrectly() {
        PasswordHasher hasher = new PasswordHasher();

        String hash1 = hasher.hash("secret123");
        String hash2 = hasher.hash("secret123");

        assertThat(hash1).startsWith("pbkdf2$").isNotEqualTo(hash2);
        assertThat(hasher.matches("secret123", hash1)).isTrue();
        assertThat(hasher.matches("wrongpass", hash1)).isFalse();

        assertThatThrownBy(() -> hasher.hash("123"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void jwtTokenServiceIssuesAndVerifiesAndRejectsTamperedOrExpiredTokens() {
        ObjectMapper mapper = new ObjectMapper();
        JwtTokenService jwtService = new JwtTokenService(
                mapper,
                "unit-test-secret-key-with-plenty-of-length-32plus",
                24
        );

        AuthenticatedUser user = new AuthenticatedUser(
                UUID.randomUUID(),
                "runner@example.com",
                "Elena Petrova",
                "runner"
        );

        String token = jwtService.issueToken(user);
        AuthenticatedUser verified = jwtService.verifyToken(token);

        assertThat(verified.userId()).isEqualTo(user.userId());
        assertThat(verified.email()).isEqualTo(user.email());
        assertThat(verified.displayName()).isEqualTo(user.displayName());
        assertThat(verified.role()).isEqualTo("runner");

        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThatThrownBy(() -> jwtService.verifyToken(tampered))
                .isInstanceOf(UnauthorizedException.class);

        JwtTokenService expiredService = new JwtTokenService(
                mapper,
                "unit-test-secret-key-with-plenty-of-length-32plus",
                -1
        );
        String expiredToken = expiredService.issueToken(user);
        assertThatThrownBy(() -> jwtService.verifyToken(expiredToken))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void requireOrganizerOrAdminAllowsOnlyPrivilegedRoles() {
        JwtTokenService jwtService = new JwtTokenService(
                new ObjectMapper(),
                "unit-test-secret-key-with-plenty-of-length-32plus",
                24
        );

        String runnerToken = jwtService.issueToken(new AuthenticatedUser(UUID.randomUUID(), "a@b.bg", "Runner", "runner"));
        String organizerToken = jwtService.issueToken(new AuthenticatedUser(UUID.randomUUID(), "o@b.bg", "Organizer", "organizer"));
        String adminToken = jwtService.issueToken(new AuthenticatedUser(UUID.randomUUID(), "ad@b.bg", "Admin", "admin"));

        assertThatThrownBy(() -> jwtService.requireOrganizerOrAdmin("Bearer " + runnerToken))
                .isInstanceOf(ForbiddenException.class);
        assertThat(jwtService.requireOrganizerOrAdmin("Bearer " + organizerToken).role()).isEqualTo("organizer");
        assertThat(jwtService.requireOrganizerOrAdmin("Bearer " + adminToken).role()).isEqualTo("admin");
    }

    @Test
    void authCodeGeneratorProducesSixDigitCodesAndDomainSeparatedHashes() {
        String code = AuthCodeGenerator.generateSixDigitCode();
        assertThat(code).matches("\\d{6}");

        assertThat(AuthCodeGenerator.normalizeCode(" 123-456 ")).isEqualTo("123456");

        String verifyHash = AuthCodeGenerator.hashCode("email_verify", "123456");
        String resetHash = AuthCodeGenerator.hashCode("password_reset", "123456");
        assertThat(verifyHash).hasSize(64);
        assertThat(verifyHash).isNotEqualTo(resetHash);
        assertThat(AuthCodeGenerator.hashCode("email_verify", "123456")).isEqualTo(verifyHash);
    }
}
