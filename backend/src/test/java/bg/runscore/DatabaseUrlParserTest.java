package bg.runscore;

import bg.runscore.config.DatabaseUrlEnvironmentPostProcessor;
import bg.runscore.config.DatabaseUrlEnvironmentPostProcessor.ParsedDatabaseUrl;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseUrlParserTest {

    @Test
    void parsesStandardPostgresUrl() {
        Optional<ParsedDatabaseUrl> parsed = DatabaseUrlEnvironmentPostProcessor.parse(
                "postgres://runscore:secret123@dpg-1234.frankfurt-postgres.render.com:5432/runscore_bg"
        );

        assertTrue(parsed.isPresent());
        assertEquals(
                "jdbc:postgresql://dpg-1234.frankfurt-postgres.render.com:5432/runscore_bg",
                parsed.get().jdbcUrl()
        );
        assertEquals("runscore", parsed.get().username());
        assertEquals("secret123", parsed.get().password());
    }

    @Test
    void parsesNeonPostgresqlUrlWithDefaultPortEncodedPasswordAndQueryParams() {
        Optional<ParsedDatabaseUrl> parsed = DatabaseUrlEnvironmentPostProcessor.parse(
                "postgresql://neondb_owner:p%40ss%2Fword@ep-cool-forest-123.eu-central-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require"
        );

        assertTrue(parsed.isPresent());
        assertEquals(
                "jdbc:postgresql://ep-cool-forest-123.eu-central-1.aws.neon.tech:5432/neondb?sslmode=require&channel_binding=require",
                parsed.get().jdbcUrl()
        );
        assertEquals("neondb_owner", parsed.get().username());
        assertEquals("p@ss/word", parsed.get().password());
    }

    @Test
    void parsesUrlWithoutPassword() {
        Optional<ParsedDatabaseUrl> parsed = DatabaseUrlEnvironmentPostProcessor.parse(
                "postgresql://runscore@localhost/runscore_bg"
        );

        assertTrue(parsed.isPresent());
        assertEquals("jdbc:postgresql://localhost:5432/runscore_bg", parsed.get().jdbcUrl());
        assertEquals("runscore", parsed.get().username());
        assertNull(parsed.get().password());
    }

    @Test
    void ignoresJdbcBlankAndMalformedUrls() {
        assertTrue(DatabaseUrlEnvironmentPostProcessor.parse(null).isEmpty());
        assertTrue(DatabaseUrlEnvironmentPostProcessor.parse("   ").isEmpty());
        assertTrue(DatabaseUrlEnvironmentPostProcessor.parse("jdbc:postgresql://localhost:5433/runscore_bg").isEmpty());
        assertTrue(DatabaseUrlEnvironmentPostProcessor.parse("http://localhost:8085").isEmpty());
        assertTrue(DatabaseUrlEnvironmentPostProcessor.parse("postgresql://user:pass@localhost/").isEmpty());
    }
}
