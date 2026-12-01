package bg.runscore.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Generates a live XML Sitemap (/sitemap.xml) backed by PostgreSQL so search engines
 * (Google, Bing) automatically discover every Bulgarian race page and active runner profile.
 */
@RestController
public class SitemapController {

    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final JdbcClient jdbcClient;
    private final String baseUrl;

    public SitemapController(
            JdbcClient jdbcClient,
            @Value("${app.frontend-url:https://runscore-bg.vercel.app}") String frontendUrl
    ) {
        this.jdbcClient = jdbcClient;
        this.baseUrl = normalizeBaseUrl(frontendUrl);
    }

    public record SitemapEntry(String path, LocalDate lastMod, String changeFreq, String priority) {
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> sitemap() {
        LocalDate today = LocalDate.now();
        List<SitemapEntry> raceEntries = jdbcClient.sql("""
                        SELECT slug, COALESCE(updated_at, start_date) AS last_mod
                        FROM races
                        ORDER BY start_date DESC
                        LIMIT 2000
                        """)
                .query((rs, rowNum) -> {
                    OffsetDateTime ts = rs.getObject("last_mod", OffsetDateTime.class);
                    return new SitemapEntry(
                            "/races/" + rs.getString("slug"),
                            ts != null ? ts.toLocalDate() : today,
                            "weekly",
                            "0.8"
                    );
                })
                .list();

        List<SitemapEntry> runnerEntries = jdbcClient.sql("""
                        SELECT slug, updated_at
                        FROM runners
                        WHERE is_hidden = FALSE
                          AND user_id IS NOT NULL
                        ORDER BY races_count DESC, updated_at DESC
                        LIMIT 1500
                        """)
                .query((rs, rowNum) -> {
                    OffsetDateTime ts = rs.getObject("updated_at", OffsetDateTime.class);
                    return new SitemapEntry(
                            "/runners/" + rs.getString("slug"),
                            ts != null ? ts.toLocalDate() : today,
                            "monthly",
                            "0.6"
                    );
                })
                .list();

        String xml = buildSitemapXml(baseUrl, today, raceEntries, runnerEntries);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                .contentType(MediaType.parseMediaType("application/xml; charset=UTF-8"))
                .body(xml);
    }

    public static String buildSitemapXml(
            String baseUrl,
            LocalDate today,
            List<SitemapEntry> raceEntries,
            List<SitemapEntry> runnerEntries
    ) {
        String cleanBase = normalizeBaseUrl(baseUrl);
        StringBuilder sb = new StringBuilder(16_384);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");

        appendUrl(sb, cleanBase + "/", today, "daily", "1.0");
        appendUrl(sb, cleanBase + "/races", today, "daily", "0.9");
        appendUrl(sb, cleanBase + "/rankings", today, "daily", "0.9");
        appendUrl(sb, cleanBase + "/runners", today, "daily", "0.9");
        appendUrl(sb, cleanBase + "/privacy", today, "monthly", "0.3");
        appendUrl(sb, cleanBase + "/terms", today, "monthly", "0.3");

        for (SitemapEntry entry : raceEntries) {
            appendUrl(sb, cleanBase + entry.path(), entry.lastMod(), entry.changeFreq(), entry.priority());
        }
        for (SitemapEntry entry : runnerEntries) {
            appendUrl(sb, cleanBase + entry.path(), entry.lastMod(), entry.changeFreq(), entry.priority());
        }

        sb.append("</urlset>\n");
        return sb.toString();
    }

    private static void appendUrl(
            StringBuilder sb,
            String loc,
            LocalDate lastMod,
            String changeFreq,
            String priority
    ) {
        sb.append("  <url>\n");
        sb.append("    <loc>").append(escapeXml(loc)).append("</loc>\n");
        if (lastMod != null) {
            sb.append("    <lastmod>").append(ISO_DATE.format(lastMod)).append("</lastmod>\n");
        }
        sb.append("    <changefreq>").append(changeFreq).append("</changefreq>\n");
        sb.append("    <priority>").append(priority).append("</priority>\n");
        sb.append("  </url>\n");
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "https://runscore-bg.vercel.app";
        }
        return raw.trim().replaceAll("/+$", "");
    }

    private static String escapeXml(String value) {
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
