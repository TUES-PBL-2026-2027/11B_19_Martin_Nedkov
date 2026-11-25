package bg.runscore.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Converts PaaS-style DATABASE_URL (postgres:// or postgresql://) into Spring Boot JDBC datasource properties
 * when SPRING_DATASOURCE_URL is not explicitly configured. Compatible with Neon, Render, and Railway.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor {

    public record ParsedDatabaseUrl(String jdbcUrl, String username, String password) {
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String explicitJdbcUrl = environment.getProperty("SPRING_DATASOURCE_URL");
        if (explicitJdbcUrl != null && !explicitJdbcUrl.isBlank()) {
            return;
        }

        String rawDatabaseUrl = environment.getProperty("DATABASE_URL");
        Optional<ParsedDatabaseUrl> parsedOpt = parse(rawDatabaseUrl);
        if (parsedOpt.isEmpty()) {
            return;
        }

        ParsedDatabaseUrl parsed = parsedOpt.get();
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("spring.datasource.url", parsed.jdbcUrl());
        if (parsed.username() != null && !parsed.username().isBlank()) {
            props.put("spring.datasource.username", parsed.username());
        }
        if (parsed.password() != null && !parsed.password().isBlank()) {
            props.put("spring.datasource.password", parsed.password());
        }

        environment.getPropertySources().addFirst(new MapPropertySource("runscore-database-url", props));
    }

    public static Optional<ParsedDatabaseUrl> parse(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return Optional.empty();
        }
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("jdbc:")) {
            return Optional.empty();
        }
        if (!trimmed.startsWith("postgres://") && !trimmed.startsWith("postgresql://")) {
            return Optional.empty();
        }

        try {
            URI uri = URI.create(trimmed);
            String host = uri.getHost();
            String rawPath = uri.getRawPath();
            if (host == null || host.isBlank() || rawPath == null || rawPath.isBlank() || "/".equals(rawPath)) {
                return Optional.empty();
            }

            int port = uri.getPort() > 0 ? uri.getPort() : 5432;
            String database = rawPath.startsWith("/") ? rawPath.substring(1) : rawPath;
            String rawQuery = uri.getRawQuery();
            String jdbcUrl = "jdbc:postgresql://" + host + ":" + port + "/" + database
                    + (rawQuery != null && !rawQuery.isBlank() ? "?" + rawQuery : "");

            String username = null;
            String password = null;
            String rawUserInfo = uri.getRawUserInfo();
            if (rawUserInfo != null && !rawUserInfo.isBlank()) {
                int colonIdx = rawUserInfo.indexOf(':');
                if (colonIdx >= 0) {
                    username = decode(rawUserInfo.substring(0, colonIdx));
                    password = decode(rawUserInfo.substring(colonIdx + 1));
                } else {
                    username = decode(rawUserInfo);
                }
            }

            return Optional.of(new ParsedDatabaseUrl(jdbcUrl, username, password));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
