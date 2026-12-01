package bg.runscore.service;

import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.dto.HomeRecordHighlightDto;
import bg.runscore.dto.RankingEntryDto;
import bg.runscore.dto.RankingsResponseDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RankingsService {

    private static final long CACHE_TTL_MS = 120_000L;

    public enum DistanceCategory {
        FIVE_K("5k", "5K", "rd.distance_km BETWEEN 4.95 AND 5.05 AND ra.surface IN ('road', 'track')"),
        TEN_K("10k", "10K", "rd.distance_km BETWEEN 9.90 AND 10.10 AND ra.surface IN ('road', 'track')"),
        HALF("half", "Half Marathon", "rd.distance_km BETWEEN 21.00 AND 21.25 AND ra.surface = 'road'"),
        MARATHON("marathon", "Marathon", "rd.distance_km BETWEEN 42.00 AND 42.40 AND ra.surface = 'road'"),
        ULTRA_50K("50k", "50K Ultra", "rd.distance_km BETWEEN 48.00 AND 55.00"),
        ULTRA_100K("100k", "100K Ultra", "rd.distance_km BETWEEN 95.00 AND 110.00");

        private final String key;
        private final String label;
        private final String sqlPredicate;

        DistanceCategory(String key, String label, String sqlPredicate) {
            this.key = key;
            this.label = label;
            this.sqlPredicate = sqlPredicate;
        }

        public String getKey() {
            return key;
        }

        public String getLabel() {
            return label;
        }

        public String getSqlPredicate() {
            return sqlPredicate;
        }

        public static DistanceCategory fromKey(String rawKey) {
            String normalized = rawKey == null ? "5k" : rawKey.trim().toLowerCase(Locale.ROOT);
            for (DistanceCategory c : values()) {
                if (c.key.equals(normalized)) {
                    return c;
                }
            }
            throw new IllegalArgumentException("Unsupported ranking category: " + rawKey);
        }
    }

    private record CachedValue<T>(T value, long cachedAtMs) {
        boolean isExpired() {
            return System.currentTimeMillis() - cachedAtMs > CACHE_TTL_MS;
        }
    }

    private record RawRankingRow(
            String runnerSlug,
            String runnerName,
            String gender,
            Integer birthYear,
            String club,
            String city,
            String raceSlug,
            String raceName,
            String distanceLabel,
            BigDecimal distanceKm,
            long finishTimeMs,
            String finishTimeFormatted,
            String pacePerKm,
            OffsetDateTime achievedDate,
            int editionYear
    ) {
    }

    private final JdbcClient jdbcClient;
    private final Map<String, CachedValue<RankingsResponseDto>> cache = new ConcurrentHashMap<>();

    public RankingsService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public static String normalizeGender(String rawGender) {
        if (rawGender == null || rawGender.isBlank()) {
            return "M";
        }
        String g = rawGender.trim().toUpperCase(Locale.ROOT);
        if ("F".equals(g) || "W".equals(g) || "WOMEN".equals(g) || "FEMALE".equals(g)) {
            return "F";
        }
        if ("M".equals(g) || "MEN".equals(g) || "MALE".equals(g)) {
            return "M";
        }
        throw new IllegalArgumentException("Unsupported ranking gender: " + rawGender);
    }

    public RankingsResponseDto getRankings(String rawCategory, String rawGender, Integer year, int rawLimit) {
        DistanceCategory category = DistanceCategory.fromKey(rawCategory);
        String gender = normalizeGender(rawGender);
        if (year != null && (year < 2000 || year > 2035)) {
            throw new IllegalArgumentException("Invalid year filter: " + year);
        }
        int limit = Math.max(1, Math.min(rawLimit, 100));

        String cacheKey = category.getKey() + "|" + gender + "|" + (year != null ? year : "all") + "|" + limit;
        CachedValue<RankingsResponseDto> cached = cache.get(cacheKey);
        if (cached != null && !cached.isExpired()) {
            return cached.value();
        }

        String sql = buildRankingsSql(category, year);

        JdbcClient.StatementSpec spec = jdbcClient.sql(sql)
                .param("gender", gender)
                .param("fetchLimit", limit + 40);
        if (year != null) {
            spec = spec.param("year", year);
        }

        List<RawRankingRow> rows = spec.query((rs, rowNum) -> {
            int rawBirthYear = rs.getInt("birth_year");
            Integer birthYear = rs.wasNull() ? null : rawBirthYear;
            return new RawRankingRow(
                    rs.getString("runner_slug"),
                    rs.getString("runner_name"),
                    rs.getString("gender"),
                    birthYear,
                    rs.getString("club"),
                    rs.getString("city"),
                    rs.getString("race_slug"),
                    rs.getString("race_name"),
                    rs.getString("distance_label"),
                    rs.getBigDecimal("distance_km"),
                    rs.getLong("finish_time_ms"),
                    rs.getString("finish_time_formatted"),
                    rs.getString("pace_per_km"),
                    rs.getObject("achieved_date", OffsetDateTime.class),
                    rs.getInt("edition_year")
            );
        }).list();

        List<RankingEntryDto> entries = new ArrayList<>(Math.min(limit, rows.size()));
        int rank = 1;
        for (RawRankingRow row : rows) {
            if (ResultSanityValidator.isAnonymousPlaceholderName(row.runnerName())) {
                continue;
            }
            if (!ResultSanityValidator.isPlausibleRunningTime(
                    row.distanceKm(),
                    Gender.fromDbValue(row.gender()),
                    RaceTime.ofMillis(row.finishTimeMs())
            )) {
                continue;
            }
            entries.add(new RankingEntryDto(
                    rank++,
                    row.runnerSlug(),
                    row.runnerName(),
                    row.gender(),
                    null,
                    row.club(),
                    row.city(),
                    row.raceSlug(),
                    row.raceName(),
                    row.distanceLabel(),
                    row.distanceKm(),
                    row.finishTimeMs(),
                    row.finishTimeFormatted(),
                    row.pacePerKm(),
                    row.achievedDate(),
                    row.editionYear()
            ));
            if (entries.size() >= limit) {
                break;
            }
        }

        RankingsResponseDto response = new RankingsResponseDto(
                category.getKey(),
                category.getLabel(),
                gender,
                year,
                entries
        );
        cache.put(cacheKey, new CachedValue<>(response, System.currentTimeMillis()));
        return response;
    }

    public List<HomeRecordHighlightDto> getRecordHighlights() {
        List<DistanceCategory> featured = List.of(
                DistanceCategory.FIVE_K,
                DistanceCategory.TEN_K,
                DistanceCategory.HALF,
                DistanceCategory.MARATHON
        );
        List<HomeRecordHighlightDto> highlights = new ArrayList<>(featured.size());
        for (DistanceCategory cat : featured) {
            List<RankingEntryDto> men = getRankings(cat.getKey(), "M", null, 1).entries();
            List<RankingEntryDto> women = getRankings(cat.getKey(), "F", null, 1).entries();
            RankingEntryDto topM = men.isEmpty() ? null : men.getFirst();
            RankingEntryDto topF = women.isEmpty() ? null : women.getFirst();
            highlights.add(new HomeRecordHighlightDto(
                    cat.getKey(),
                    cat.getLabel(),
                    topM != null ? topM.runnerName() : null,
                    topM != null ? topM.runnerSlug() : null,
                    topM != null ? topM.finishTimeFormatted() : null,
                    topM != null ? topM.raceName() : null,
                    topF != null ? topF.runnerName() : null,
                    topF != null ? topF.runnerSlug() : null,
                    topF != null ? topF.finishTimeFormatted() : null,
                    topF != null ? topF.raceName() : null
            ));
        }
        return highlights;
    }

    public static String buildRankingsSql(DistanceCategory category, Integer year) {
        String yearClause = year != null
                ? "                      AND COALESCE(ra.edition_year, EXTRACT(YEAR FROM ra.start_date)::INTEGER) = :year\n"
                : "";
        return """
                WITH best_per_runner AS (
                    SELECT DISTINCT ON (res.runner_id)
                           run.slug AS runner_slug,
                           run.full_name AS runner_name,
                           run.gender,
                           run.birth_year,
                           run.club,
                           run.city,
                           ra.slug AS race_slug,
                           ra.name AS race_name,
                           rd.label AS distance_label,
                           rd.distance_km,
                           res.finish_time_ms,
                           format_duration_ms(res.finish_time_ms) AS finish_time_formatted,
                           format_pace_per_km(res.finish_time_ms, rd.distance_km) AS pace_per_km,
                           ra.start_date AS achieved_date,
                           COALESCE(ra.edition_year, EXTRACT(YEAR FROM ra.start_date)::INTEGER) AS edition_year
                    FROM results res
                    JOIN race_distances rd ON rd.id = res.race_distance_id
                    JOIN races ra ON ra.id = rd.race_id
                    JOIN runners run ON run.id = res.runner_id
                    WHERE COALESCE(rd.ranking_mode, 'time') = 'time'
                      AND res.status = 'finished'
                      AND res.finish_time_ms IS NOT NULL
                      AND res.finish_time_ms > 0
                      AND run.is_hidden = FALSE
                      AND (run.nationality IS NULL OR UPPER(run.nationality) = 'BUL')
                      AND run.gender = :gender
                      AND (%s)
                %s    ORDER BY res.runner_id, res.finish_time_ms ASC, ra.start_date DESC
                )
                SELECT *
                FROM best_per_runner
                ORDER BY finish_time_ms ASC, achieved_date ASC
                LIMIT :fetchLimit
                """.formatted(category.getSqlPredicate(), yearClause);
    }
}
