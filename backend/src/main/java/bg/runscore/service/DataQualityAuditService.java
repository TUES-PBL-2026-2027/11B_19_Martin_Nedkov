package bg.runscore.service;

import bg.runscore.dto.DataQualityAuditDto;
import bg.runscore.dto.DataQualityAuditDto.AuditIssueDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs live SQL anomaly checks across all races and results so admins/organizers can
 * spot bad distances, DNF split leaks, empty feeds, or duplicate editions in one click.
 */
@Service
public class DataQualityAuditService {

    private final JdbcClient jdbcClient;

    public DataQualityAuditService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public DataQualityAuditDto runAudit() {
        List<AuditIssueDto> fastPace = findTooFastWinnerPaces();
        List<AuditIssueDto> mixedSpread = new ArrayList<>();
        mixedSpread.addAll(findMixedDistanceSpread());
        mixedSpread.addAll(findWinnerGapOutliers());
        mixedSpread.addAll(findDuplicateDistanceTabs());
        List<AuditIssueDto> slowPace = findTooSlowWinnerPaces();
        List<AuditIssueDto> emptyCompleted = findEmptyCompletedRaces();
        List<AuditIssueDto> duplicates = findDuplicateSameDayEditions();

        List<AuditIssueDto> all = new ArrayList<>();
        all.addAll(fastPace);
        all.addAll(mixedSpread);
        all.addAll(duplicates);
        all.addAll(slowPace);
        all.addAll(emptyCompleted);

        return new DataQualityAuditDto(
                OffsetDateTime.now(),
                all.size(),
                fastPace.size(),
                slowPace.size(),
                mixedSpread.size(),
                emptyCompleted.size(),
                duplicates.size(),
                all
        );
    }

    private List<AuditIssueDto> findTooFastWinnerPaces() {
        return jdbcClient.sql("""
                        WITH gender_best AS (
                            SELECT ra.slug, ra.name, ra.surface, rd.label, rd.distance_km,
                                   COUNT(*)::INTEGER AS finishers,
                                   MIN(res.finish_time_ms) AS overall_min,
                                   MIN(res.finish_time_ms) FILTER (WHERE run.gender = 'F') AS female_min
                            FROM results res
                            JOIN race_distances rd ON rd.id = res.race_distance_id
                            JOIN races ra ON ra.id = rd.race_id
                            JOIN runners run ON run.id = res.runner_id
                            WHERE rd.ranking_mode = 'time'
                              AND res.status = 'finished'
                              AND res.finish_time_ms IS NOT NULL
                            GROUP BY ra.slug, ra.name, ra.surface, rd.id, rd.label, rd.distance_km
                        )
                        SELECT slug, name, surface, label, finishers,
                               CASE
                                   WHEN female_min IS NOT NULL AND (
                                       (distance_km >= 20 AND (female_min / 1000.0) / distance_km < 180)
                                       OR (distance_km >= 5 AND distance_km < 20 AND (female_min / 1000.0) / distance_km < 172)
                                       OR (distance_km < 5 AND (female_min / 1000.0) / distance_km < 158)
                                   ) THEN 'Women #1 ' || format_duration_ms(female_min) || ' (' || format_pace_per_km(female_min, distance_km) || ' /km)'
                                   ELSE '#1 winner ' || format_duration_ms(overall_min) || ' (' || format_pace_per_km(overall_min, distance_km) || ' /km)'
                               END AS detail,
                               LEAST(
                                   (overall_min / 1000.0) / distance_km,
                                   COALESCE((female_min / 1000.0) / distance_km, 9999)
                               ) AS sort_pace
                        FROM gender_best
                        WHERE (distance_km >= 5 AND (overall_min / 1000.0) / distance_km < 165)
                           OR (distance_km < 5 AND (overall_min / 1000.0) / distance_km < 145)
                           OR (female_min IS NOT NULL AND (
                               (distance_km >= 20 AND (female_min / 1000.0) / distance_km < 180)
                               OR (distance_km >= 5 AND distance_km < 20 AND (female_min / 1000.0) / distance_km < 172)
                               OR (distance_km < 5 AND (female_min / 1000.0) / distance_km < 158)
                           ))
                        ORDER BY sort_pace ASC
                        LIMIT 40
                        """)
                .query((rs, rowNum) -> new AuditIssueDto(
                        "fast_pace",
                        "high",
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("label"),
                        rs.getString("surface"),
                        rs.getInt("finishers"),
                        rs.getString("detail")
                ))
                .list();
    }

    private List<AuditIssueDto> findMixedDistanceSpread() {
        return jdbcClient.sql("""
                        WITH stats AS (
                            SELECT ra.slug, ra.name, ra.surface, rd.label,
                                   COUNT(*)::INTEGER AS finishers,
                                   MIN(res.finish_time_ms) AS min_ms,
                                   MIN(res.finish_time_ms) FILTER (WHERE run.gender = 'M') AS min_m,
                                   MIN(res.finish_time_ms) FILTER (WHERE run.gender = 'F') AS min_f,
                                   PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY res.finish_time_ms) AS p50_ms
                            FROM results res
                            JOIN race_distances rd ON rd.id = res.race_distance_id
                            JOIN races ra ON ra.id = rd.race_id
                            JOIN runners run ON run.id = res.runner_id
                            WHERE rd.ranking_mode = 'time'
                              AND res.status = 'finished'
                              AND res.finish_time_ms IS NOT NULL
                            GROUP BY ra.slug, ra.name, ra.surface, rd.id, rd.label
                            HAVING COUNT(*) >= 8
                        )
                        SELECT slug, name, surface, label, finishers,
                               format_duration_ms(min_m) AS m1,
                               format_duration_ms(min_f) AS f1,
                               format_duration_ms(p50_ms::BIGINT) AS med,
                               ROUND((p50_ms::numeric / NULLIF(min_ms, 0)), 2) AS med_ratio
                        FROM stats
                        WHERE (min_m IS NOT NULL AND min_f IS NOT NULL
                               AND (min_f::numeric / min_m > 1.80 OR min_m::numeric / min_f > 1.80))
                           OR (p50_ms::numeric / min_ms > 2.80)
                        ORDER BY med_ratio DESC NULLS LAST
                        LIMIT 40
                        """)
                .query((rs, rowNum) -> new AuditIssueDto(
                        "mixed_spread",
                        "high",
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("label"),
                        rs.getString("surface"),
                        rs.getInt("finishers"),
                        "M #1: " + nonNull(rs.getString("m1"))
                                + " · F #1: " + nonNull(rs.getString("f1"))
                                + " · Median: " + nonNull(rs.getString("med"))
                                + " (" + rs.getBigDecimal("med_ratio") + "x)"
                ))
                .list();
    }

    private List<AuditIssueDto> findWinnerGapOutliers() {
        return jdbcClient.sql("""
                        WITH ranked AS (
                            SELECT ra.slug, ra.name, ra.surface, rd.id AS distance_id, rd.label,
                                   res.finish_time_ms,
                                   run.gender,
                                   ROW_NUMBER() OVER (PARTITION BY rd.id ORDER BY res.finish_time_ms ASC) AS rn,
                                   ROW_NUMBER() OVER (PARTITION BY rd.id, run.gender ORDER BY res.finish_time_ms ASC) AS g_rn,
                                   COUNT(*) OVER (PARTITION BY rd.id)::INTEGER AS total_fin,
                                   COUNT(*) FILTER (WHERE run.gender = 'F') OVER (PARTITION BY rd.id)::INTEGER AS f_fin
                            FROM results res
                            JOIN race_distances rd ON rd.id = res.race_distance_id
                            JOIN races ra ON ra.id = rd.race_id
                            JOIN runners run ON run.id = res.runner_id
                            WHERE COALESCE(rd.ranking_mode, 'time') = 'time'
                              AND res.status = 'finished'
                              AND res.finish_time_ms IS NOT NULL
                              AND res.finish_time_ms > 0
                        ),
                        agg AS (
                            SELECT slug, name, surface, distance_id, label,
                                   MAX(total_fin) AS finishers,
                                   MAX(f_fin) AS f_finishers,
                                   MIN(finish_time_ms) FILTER (WHERE rn = 1) AS m1,
                                   MIN(finish_time_ms) FILTER (WHERE rn = 2) AS m2,
                                   MIN(finish_time_ms) FILTER (WHERE gender = 'F' AND g_rn = 1) AS f1,
                                   MIN(finish_time_ms) FILTER (WHERE gender = 'F' AND g_rn = 2) AS f2
                            FROM ranked
                            GROUP BY slug, name, surface, distance_id, label
                        )
                        SELECT slug, name, surface, label, finishers,
                               CASE
                                   WHEN f_finishers >= 10 AND f1 IS NOT NULL AND f2 IS NOT NULL AND f1::numeric / f2 < 0.78 THEN
                                       'Women #1 outlier: ' || format_duration_ms(f1) || ' vs #2 ' || format_duration_ms(f2)
                                       || ' (' || ROUND(f1::numeric / f2, 2) || 'x)'
                                   ELSE
                                       'Overall #1 outlier: ' || format_duration_ms(m1) || ' vs #2 ' || format_duration_ms(m2)
                                       || ' (' || ROUND(m1::numeric / m2, 2) || 'x)'
                               END AS detail
                        FROM agg
                        WHERE (finishers >= 15 AND m1 IS NOT NULL AND m2 IS NOT NULL AND m1::numeric / m2 < 0.78)
                           OR (f_finishers >= 10 AND f1 IS NOT NULL AND f2 IS NOT NULL AND f1::numeric / f2 < 0.78)
                        ORDER BY LEAST(
                            COALESCE(m1::numeric / NULLIF(m2, 0), 1),
                            COALESCE(f1::numeric / NULLIF(f2, 0), 1)
                        ) ASC
                        LIMIT 30
                        """)
                .query((rs, rowNum) -> new AuditIssueDto(
                        "winner_outlier",
                        "high",
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("label"),
                        rs.getString("surface"),
                        rs.getInt("finishers"),
                        rs.getString("detail")
                ))
                .list();
    }

    private List<AuditIssueDto> findDuplicateDistanceTabs() {
        return jdbcClient.sql("""
                        WITH dist_stats AS (
                            SELECT ra.id AS race_id, ra.slug, ra.name, ra.surface,
                                   rd.id AS distance_id, rd.label,
                                   COUNT(*)::INTEGER AS finishers,
                                   MIN(res.finish_time_ms) AS min_ms
                            FROM results res
                            JOIN race_distances rd ON rd.id = res.race_distance_id
                            JOIN races ra ON ra.id = rd.race_id
                            WHERE COALESCE(rd.ranking_mode, 'time') = 'time'
                              AND res.status = 'finished'
                              AND res.finish_time_ms IS NOT NULL
                            GROUP BY ra.id, ra.slug, ra.name, ra.surface, rd.id, rd.label
                            HAVING COUNT(*) >= 5
                        )
                        SELECT a.slug, a.name, a.surface,
                               a.label || ' == ' || b.label AS label,
                               a.finishers,
                               'Identical ' || a.finishers || ' finishers & #1 ' || format_duration_ms(a.min_ms) AS detail
                        FROM dist_stats a
                        JOIN dist_stats b ON a.race_id = b.race_id
                                          AND a.distance_id < b.distance_id
                                          AND a.finishers = b.finishers
                                          AND a.min_ms = b.min_ms
                        ORDER BY a.finishers DESC
                        LIMIT 30
                        """)
                .query((rs, rowNum) -> new AuditIssueDto(
                        "duplicate_distance",
                        "medium",
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("label"),
                        rs.getString("surface"),
                        rs.getInt("finishers"),
                        rs.getString("detail")
                ))
                .list();
    }

    private List<AuditIssueDto> findTooSlowWinnerPaces() {
        return jdbcClient.sql("""
                        SELECT ra.slug, ra.name, ra.surface, rd.label,
                               COUNT(*)::INTEGER AS finishers,
                               format_duration_ms(MIN(res.finish_time_ms)) AS winner_time,
                               format_pace_per_km(MIN(res.finish_time_ms), rd.distance_km) AS winner_pace
                        FROM results res
                        JOIN race_distances rd ON rd.id = res.race_distance_id
                        JOIN races ra ON ra.id = rd.race_id
                        WHERE rd.ranking_mode = 'time'
                          AND res.status = 'finished'
                          AND res.finish_time_ms IS NOT NULL
                        GROUP BY ra.slug, ra.name, ra.surface, rd.id, rd.label, rd.distance_km
                        HAVING COUNT(*) >= 3
                           AND ((ra.surface = 'road' AND (MIN(res.finish_time_ms) / 1000.0) / rd.distance_km > 480)
                             OR (ra.surface <> 'road' AND (MIN(res.finish_time_ms) / 1000.0) / rd.distance_km > 720))
                        ORDER BY (MIN(res.finish_time_ms) / 1000.0) / rd.distance_km DESC
                        LIMIT 30
                        """)
                .query((rs, rowNum) -> new AuditIssueDto(
                        "slow_pace",
                        "medium",
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("label"),
                        rs.getString("surface"),
                        rs.getInt("finishers"),
                        "#1 winner " + rs.getString("winner_time") + " (" + rs.getString("winner_pace") + " /km)"
                ))
                .list();
    }

    private List<AuditIssueDto> findEmptyCompletedRaces() {
        return jdbcClient.sql("""
                        SELECT ra.slug, ra.name, ra.surface, ra.start_date::date::TEXT AS dt
                        FROM races ra
                        LEFT JOIN race_distances rd ON rd.race_id = ra.id
                        LEFT JOIN results res ON res.race_distance_id = rd.id
                        WHERE ra.status = 'completed'
                          AND ra.slug NOT LIKE 'kb%'
                        GROUP BY ra.id, ra.slug, ra.name, ra.surface, ra.start_date
                        HAVING COUNT(res.id) = 0
                        ORDER BY ra.start_date DESC
                        LIMIT 40
                        """)
                .query((rs, rowNum) -> new AuditIssueDto(
                        "empty_completed",
                        "low",
                        rs.getString("slug"),
                        rs.getString("name"),
                        "—",
                        rs.getString("surface"),
                        0,
                        "Completed on " + rs.getString("dt") + " with 0 imported results"
                ))
                .list();
    }

    private List<AuditIssueDto> findDuplicateSameDayEditions() {
        return jdbcClient.sql("""
                        WITH dup_groups AS (
                            SELECT series_id, start_date::date AS dt, COUNT(*)::INTEGER AS cnt
                            FROM races
                            WHERE series_id IS NOT NULL
                            GROUP BY series_id, start_date::date
                            HAVING COUNT(*) > 1
                        )
                        SELECT DISTINCT ON (dg.series_id, dg.dt)
                               r.slug, r.name, r.surface, dg.dt::TEXT AS dt, dg.cnt
                        FROM dup_groups dg
                        JOIN races r ON r.series_id = dg.series_id AND r.start_date::date = dg.dt
                        ORDER BY dg.series_id, dg.dt DESC, r.updated_at DESC
                        LIMIT 30
                        """)
                .query((rs, rowNum) -> new AuditIssueDto(
                        "duplicate_edition",
                        "medium",
                        rs.getString("slug"),
                        rs.getString("name"),
                        "—",
                        rs.getString("surface"),
                        0,
                        rs.getInt("cnt") + " duplicate editions on " + rs.getString("dt")
                ))
                .list();
    }

    private String nonNull(String value) {
        return value != null ? value : "—";
    }
}
