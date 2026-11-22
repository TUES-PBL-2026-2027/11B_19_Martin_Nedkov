package bg.runscore.domain;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.domain.auth.PasswordHasher;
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
                "martin@runscore.bg",
                "Мартин Недков",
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
}
