package bg.runscore.repository;

import bg.runscore.domain.model.ResultStatus;
import bg.runscore.dto.LeaderboardEntryDto;
import bg.runscore.dto.LiveStandingDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class PostgresResultRepository implements ResultRepository {

    private final JdbcClient jdbcClient;
    private final JdbcTemplate jdbcTemplate;

    public PostgresResultRepository(JdbcClient jdbcClient, JdbcTemplate jdbcTemplate) {
        this.jdbcClient = jdbcClient;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<LeaderboardEntryDto> findLeaderboard(String raceSlug, UUID distanceId, String gender, String searchQuery) {
        StringBuilder cte = new StringBuilder("""
                WITH base AS (
                    SELECT res.id AS result_id,
                           run.id AS runner_id,
                           run.slug AS runner_slug,
                           res.bib_number,
                           CASE WHEN run.is_hidden THEN 'Hidden Runner' ELSE run.full_name END AS runner_name,
                           run.gender,
                           CASE WHEN run.is_hidden THEN NULL ELSE run.club END AS club,
                           res.category,
                           res.status,
                           rd.id AS race_distance_id,
                           rd.label AS distance_label,
                           rd.distance_km,
                           rd.ranking_mode,
                           res.distance_achieved_km,
                           res.laps_completed,
                           res.finish_time_ms,
                           format_duration_ms(res.finish_time_ms) AS finish_time_formatted,
                           CASE
                               WHEN rd.ranking_mode = 'distance' THEN
                                   format_pace_per_km(res.finish_time_ms, res.distance_achieved_km)
                               ELSE
                                   format_pace_per_km(res.finish_time_ms, rd.distance_km)
                           END AS pace_per_km,
                           CASE
                               WHEN (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                                 OR (rd.ranking_mode = 'time' AND res.status = 'finished' AND res.finish_time_ms IS NOT NULL) THEN
                                   RANK() OVER (
                                       PARTITION BY res.race_distance_id
                                       ORDER BY
                                           CASE
                                               WHEN (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                                                 OR (rd.ranking_mode = 'time' AND res.status = 'finished' AND res.finish_time_ms IS NOT NULL) THEN 0
                                               ELSE 1
                                           END,
                                           CASE WHEN rd.ranking_mode = 'distance' THEN -COALESCE(res.distance_achieved_km, 0) ELSE 0 END ASC,
                                           CASE WHEN rd.ranking_mode = 'distance' THEN -COALESCE(res.laps_completed, 0) ELSE 0 END ASC,
                                           CASE WHEN rd.ranking_mode = 'distance' AND res.status = 'finished' THEN 0 ELSE 1 END ASC,
                                           res.finish_time_ms ASC NULLS LAST
                                   )
                           END AS overall_rank,
                           CASE
                               WHEN (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                                 OR (rd.ranking_mode = 'time' AND res.status = 'finished' AND res.finish_time_ms IS NOT NULL) THEN
                                   RANK() OVER (
                                       PARTITION BY res.race_distance_id, run.gender
                                       ORDER BY
                                           CASE
                                               WHEN (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                                                 OR (rd.ranking_mode = 'time' AND res.status = 'finished' AND res.finish_time_ms IS NOT NULL) THEN 0
                                               ELSE 1
                                           END,
                                           CASE WHEN rd.ranking_mode = 'distance' THEN -COALESCE(res.distance_achieved_km, 0) ELSE 0 END ASC,
                                           CASE WHEN rd.ranking_mode = 'distance' THEN -COALESCE(res.laps_completed, 0) ELSE 0 END ASC,
                                           CASE WHEN rd.ranking_mode = 'distance' AND res.status = 'finished' THEN 0 ELSE 1 END ASC,
                                           res.finish_time_ms ASC NULLS LAST
                                   )
                           END AS gender_rank,
                           CASE
                               WHEN ((rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                                  OR (rd.ranking_mode = 'time' AND res.status = 'finished' AND res.finish_time_ms IS NOT NULL))
                                 AND res.category IS NOT NULL THEN
                                   RANK() OVER (
                                       PARTITION BY res.race_distance_id, res.category
                                       ORDER BY
                                           CASE
                                               WHEN (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                                                 OR (rd.ranking_mode = 'time' AND res.status = 'finished' AND res.finish_time_ms IS NOT NULL) THEN 0
                                               ELSE 1
                                           END,
                                           CASE WHEN rd.ranking_mode = 'distance' THEN -COALESCE(res.distance_achieved_km, 0) ELSE 0 END ASC,
                                           CASE WHEN rd.ranking_mode = 'distance' THEN -COALESCE(res.laps_completed, 0) ELSE 0 END ASC,
                                           CASE WHEN rd.ranking_mode = 'distance' AND res.status = 'finished' THEN 0 ELSE 1 END ASC,
                                           res.finish_time_ms ASC NULLS LAST
                                   )
                           END AS category_rank
                    FROM races ra
                    JOIN race_distances rd ON rd.race_id = ra.id
                    JOIN results res ON res.race_distance_id = rd.id
                    JOIN runners run ON run.id = res.runner_id
                    WHERE ra.slug = :raceSlug
                """);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("raceSlug", raceSlug);

        if (distanceId != null) {
            cte.append(" AND rd.id = :distanceId");
            params.put("distanceId", distanceId);
        }

        cte.append("""
                )
                SELECT result_id, runner_id, runner_slug, bib_number, runner_name,
                       gender, club, category, status, distance_label, distance_km,
                       ranking_mode, distance_achieved_km, laps_completed,
                       finish_time_ms, finish_time_formatted, pace_per_km,
                       overall_rank, gender_rank, category_rank
                FROM base
                WHERE 1 = 1
                """);

        if (gender != null && !gender.isBlank()) {
            cte.append(" AND UPPER(gender) = UPPER(:gender)");
            params.put("gender", gender.trim());
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            cte.append("""
                     AND (
                         runner_name ILIKE :q
                         OR COALESCE(bib_number, '') ILIKE :q
                         OR COALESCE(club, '') ILIKE :q
                     )
                    """);
            params.put("q", "%" + searchQuery.trim() + "%");
        }

        cte.append(" ORDER BY distance_km ASC, overall_rank ASC NULLS LAST, bib_number ASC NULLS LAST");

        JdbcClient.StatementSpec spec = jdbcClient.sql(cte.toString());
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            spec = spec.param(entry.getKey(), entry.getValue());
        }

        return spec.query(this::mapLeaderboardEntry).list();
    }

    @Override
    public List<LiveStandingDto> findLiveStandings(String raceSlug, UUID distanceId) {
        StringBuilder sql = new StringBuilder("""
                SELECT live_rank, bib_number, runner_name, gender, club, status,
                       distance_label, last_checkpoint_name, last_checkpoint_km,
                       elapsed_ms, elapsed_formatted, current_pace_per_km, recorded_at
                FROM v_live_standings
                WHERE race_slug = :raceSlug
                """);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("raceSlug", raceSlug);

        if (distanceId != null) {
            sql.append(" AND race_distance_id = :distanceId");
            params.put("distanceId", distanceId);
        }

        sql.append(" ORDER BY live_rank ASC, bib_number ASC NULLS LAST");

        JdbcClient.StatementSpec spec = jdbcClient.sql(sql.toString());
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            spec = spec.param(entry.getKey(), entry.getValue());
        }

        return spec.query((rs, rowNum) -> new LiveStandingDto(
                rs.getInt("live_rank"),
                rs.getString("bib_number"),
                rs.getString("runner_name"),
                rs.getString("gender"),
                rs.getString("club"),
                rs.getString("status"),
                rs.getString("distance_label"),
                rs.getString("last_checkpoint_name"),
                rs.getBigDecimal("last_checkpoint_km"),
                rs.getLong("elapsed_ms"),
                rs.getString("elapsed_formatted"),
                rs.getString("current_pace_per_km"),
                rs.getObject("recorded_at", OffsetDateTime.class)
        )).list();
    }

    @Override
    public void upsertResult(
            UUID raceDistanceId,
            UUID runnerId,
            String bibNumber,
            ResultStatus status,
            Long finishTimeMs,
            String category,
            BigDecimal distanceAchievedKm,
            Integer lapsCompleted
    ) {
        if (bibNumber != null && !bibNumber.isBlank()) {
            jdbcClient.sql("""
                            UPDATE results
                            SET bib_number = NULL
                            WHERE race_distance_id = :raceDistanceId
                              AND bib_number = :bibNumber
                              AND runner_id <> :runnerId
                            """)
                    .param("raceDistanceId", raceDistanceId)
                    .param("bibNumber", bibNumber)
                    .param("runnerId", runnerId)
                    .update();
        }
        jdbcClient.sql("""
                        INSERT INTO results (
                            race_distance_id, runner_id, bib_number, status, finish_time_ms, category,
                            distance_achieved_km, laps_completed
                        )
                        VALUES (
                            :raceDistanceId, :runnerId, :bibNumber, :status, :finishTimeMs, :category,
                            :distanceAchievedKm, :lapsCompleted
                        )
                        ON CONFLICT (race_distance_id, runner_id)
                        DO UPDATE SET
                            bib_number = COALESCE(EXCLUDED.bib_number, results.bib_number),
                            status = EXCLUDED.status,
                            finish_time_ms = EXCLUDED.finish_time_ms,
                            category = COALESCE(EXCLUDED.category, results.category),
                            distance_achieved_km = COALESCE(EXCLUDED.distance_achieved_km, results.distance_achieved_km),
                            laps_completed = COALESCE(EXCLUDED.laps_completed, results.laps_completed),
                            updated_at = NOW()
                        """)
                .param("raceDistanceId", raceDistanceId)
                .param("runnerId", runnerId)
                .param("bibNumber", bibNumber, Types.VARCHAR)
                .param("status", status.getDbValue())
                .param("finishTimeMs", finishTimeMs, Types.BIGINT)
                .param("category", category, Types.VARCHAR)
                .param("distanceAchievedKm", distanceAchievedKm, Types.NUMERIC)
                .param("lapsCompleted", lapsCompleted, Types.INTEGER)
                .update();
    }

    @Override
    public Optional<UUID> findResultIdByDistanceAndBib(UUID raceDistanceId, String bibNumber) {
        return jdbcClient.sql("""
                        SELECT id
                        FROM results
                        WHERE race_distance_id = :raceDistanceId
                          AND bib_number = :bibNumber
                        """)
                .param("raceDistanceId", raceDistanceId)
                .param("bibNumber", bibNumber.trim())
                .query(UUID.class)
                .optional();
    }

    @Override
    public void upsertSplitEvent(UUID resultId, UUID checkpointId, OffsetDateTime recordedAt, long elapsedMs) {
        jdbcClient.sql("""
                        INSERT INTO split_events (result_id, checkpoint_id, recorded_at, elapsed_ms)
                        VALUES (:resultId, :checkpointId, :recordedAt, :elapsedMs)
                        ON CONFLICT (result_id, checkpoint_id)
                        DO UPDATE SET
                            recorded_at = EXCLUDED.recorded_at,
                            elapsed_ms = EXCLUDED.elapsed_ms
                        """)
                .param("resultId", resultId)
                .param("checkpointId", checkpointId)
                .param("recordedAt", recordedAt)
                .param("elapsedMs", elapsedMs)
                .update();
    }

    @Override
    public boolean isLastCheckpoint(UUID raceDistanceId, UUID checkpointId) {
        Boolean isLast = jdbcClient.sql("""
                        SELECT cp.order_index = (
                            SELECT MAX(order_index)
                            FROM checkpoints
                            WHERE race_distance_id = :raceDistanceId
                        )
                        FROM checkpoints cp
                        WHERE cp.id = :checkpointId
                        """)
                .param("raceDistanceId", raceDistanceId)
                .param("checkpointId", checkpointId)
                .query(Boolean.class)
                .optional()
                .orElse(false);
        return Boolean.TRUE.equals(isLast);
    }

    @Override
    public void markResultStatusAndFinishTime(UUID resultId, ResultStatus status, Long finishTimeMs) {
        jdbcClient.sql("""
                        UPDATE results
                        SET status = :status,
                            finish_time_ms = COALESCE(:finishTimeMs, finish_time_ms),
                            updated_at = NOW()
                        WHERE id = :resultId
                        """)
                .param("status", status.getDbValue())
                .param("finishTimeMs", finishTimeMs, Types.BIGINT)
                .param("resultId", resultId)
                .update();
    }

    @Override
    public int countResultsByDistance(UUID raceDistanceId) {
        Integer count = jdbcClient.sql("""
                        SELECT COUNT(*)::INTEGER
                        FROM results
                        WHERE race_distance_id = :raceDistanceId
                        """)
                .param("raceDistanceId", raceDistanceId)
                .query(Integer.class)
                .single();
        return count != null ? count : 0;
    }

    @Override
    public int deleteResultsNotInRunnerSet(UUID raceDistanceId, Set<UUID> validRunnerIds) {
        if (validRunnerIds == null || validRunnerIds.isEmpty()) {
            return 0;
        }
        UUID[] idArray = validRunnerIds.toArray(UUID[]::new);
        return jdbcTemplate.update((Connection conn) -> {
            PreparedStatement ps = conn.prepareStatement("""
                    DELETE FROM results
                    WHERE race_distance_id = ?
                      AND NOT (runner_id = ANY(?))
                    """);
            ps.setObject(1, raceDistanceId);
            Array sqlArray = conn.createArrayOf("uuid", idArray);
            ps.setArray(2, sqlArray);
            return ps;
        });
    }

    private LeaderboardEntryDto mapLeaderboardEntry(ResultSet rs, int rowNum) throws SQLException {
        return new LeaderboardEntryDto(
                rs.getObject("result_id", UUID.class),
                rs.getObject("runner_id", UUID.class),
                rs.getString("runner_slug"),
                rs.getString("bib_number"),
                rs.getString("runner_name"),
                rs.getString("gender"),
                rs.getString("club"),
                rs.getString("category"),
                rs.getString("status"),
                rs.getString("distance_label"),
                rs.getBigDecimal("distance_km"),
                toNullableLong(rs, "finish_time_ms"),
                rs.getString("finish_time_formatted"),
                rs.getString("pace_per_km"),
                toNullableInt(rs, "overall_rank"),
                toNullableInt(rs, "gender_rank"),
                toNullableInt(rs, "category_rank"),
                rs.getString("ranking_mode"),
                rs.getBigDecimal("distance_achieved_km"),
                toNullableInt(rs, "laps_completed")
        );
    }

    private Integer toNullableInt(ResultSet rs, String col) throws SQLException {
        Object value = rs.getObject(col);
        return value != null ? ((Number) value).intValue() : null;
    }

    private Long toNullableLong(ResultSet rs, String col) throws SQLException {
        Object value = rs.getObject(col);
        return value != null ? ((Number) value).longValue() : null;
    }
}
