package bg.runscore.repository;

import bg.runscore.dto.CreateSyncSourceRequest;
import bg.runscore.dto.SyncRunDto;
import bg.runscore.dto.SyncSourceDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PostgresSyncRepository implements SyncRepository {

    private static final String SOURCE_SELECT = """
            SELECT ss.id, ss.race_distance_id, r.slug AS race_slug, r.name AS race_name,
                   rd.label AS distance_label, ss.provider_key, ss.source_url,
                   ss.enabled, ss.poll_interval_seconds, ss.last_synced_at
            FROM sync_sources ss
            JOIN race_distances rd ON rd.id = ss.race_distance_id
            JOIN races r ON r.id = rd.race_id
            """;

    private final JdbcClient jdbcClient;

    public PostgresSyncRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<SyncSourceDto> findAllSources() {
        return jdbcClient.sql(SOURCE_SELECT + " ORDER BY ss.enabled DESC, ss.created_at DESC")
                .query(this::mapSource)
                .list();
    }

    @Override
    public List<SyncSourceDto> findDueEnabledSources() {
        return jdbcClient.sql(SOURCE_SELECT + """
                        WHERE ss.enabled = TRUE
                          AND (
                              ss.last_synced_at IS NULL
                              OR ss.last_synced_at + make_interval(secs => ss.poll_interval_seconds) <= NOW()
                          )
                        ORDER BY ss.last_synced_at ASC NULLS FIRST
                        """)
                .query(this::mapSource)
                .list();
    }

    @Override
    public Optional<SyncSourceDto> findSourceById(UUID sourceId) {
        return jdbcClient.sql(SOURCE_SELECT + " WHERE ss.id = :id")
                .param("id", sourceId)
                .query(this::mapSource)
                .optional();
    }

    @Override
    public SyncSourceDto createOrUpdateSource(CreateSyncSourceRequest request) {
        UUID id = jdbcClient.sql("""
                        INSERT INTO sync_sources (
                            race_distance_id, provider_key, source_url, enabled, poll_interval_seconds
                        )
                        VALUES (
                            :raceDistanceId, :providerKey, :sourceUrl, :enabled, :pollIntervalSeconds
                        )
                        ON CONFLICT (race_distance_id, provider_key)
                        DO UPDATE SET
                            source_url = EXCLUDED.source_url,
                            enabled = EXCLUDED.enabled,
                            poll_interval_seconds = EXCLUDED.poll_interval_seconds
                        RETURNING id
                        """)
                .param("raceDistanceId", request.raceDistanceId())
                .param("providerKey", request.providerKey().trim())
                .param("sourceUrl", request.sourceUrl(), Types.VARCHAR)
                .param("enabled", request.enabled())
                .param("pollIntervalSeconds", request.pollIntervalSeconds())
                .query(UUID.class)
                .single();

        return findSourceById(id).orElseThrow();
    }

    @Override
    public void updateEnabled(UUID sourceId, boolean enabled) {
        jdbcClient.sql("UPDATE sync_sources SET enabled = :enabled WHERE id = :id")
                .param("enabled", enabled)
                .param("id", sourceId)
                .update();
    }

    @Override
    public void markLastSyncedAt(UUID sourceId, OffsetDateTime syncedAt) {
        jdbcClient.sql("UPDATE sync_sources SET last_synced_at = :syncedAt WHERE id = :id")
                .param("syncedAt", syncedAt)
                .param("id", sourceId)
                .update();
    }

    @Override
    public SyncRunDto recordRun(
            UUID syncSourceId,
            String triggerType,
            String status,
            int recordsProcessed,
            String message,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt
    ) {
        UUID runId = jdbcClient.sql("""
                        INSERT INTO sync_runs (
                            sync_source_id, trigger_type, status, records_processed,
                            message, started_at, finished_at
                        )
                        VALUES (
                            :syncSourceId, :triggerType, :status, :recordsProcessed,
                            :message, :startedAt, :finishedAt
                        )
                        RETURNING id
                        """)
                .param("syncSourceId", syncSourceId)
                .param("triggerType", triggerType)
                .param("status", status)
                .param("recordsProcessed", recordsProcessed)
                .param("message", message, Types.VARCHAR)
                .param("startedAt", startedAt)
                .param("finishedAt", finishedAt)
                .query(UUID.class)
                .single();

        return jdbcClient.sql("""
                        SELECT sr.id, sr.sync_source_id, r.slug AS race_slug, r.name AS race_name,
                               rd.label AS distance_label, ss.provider_key, sr.trigger_type,
                               sr.status, sr.records_processed, sr.message, sr.started_at, sr.finished_at
                        FROM sync_runs sr
                        JOIN sync_sources ss ON ss.id = sr.sync_source_id
                        JOIN race_distances rd ON rd.id = ss.race_distance_id
                        JOIN races r ON r.id = rd.race_id
                        WHERE sr.id = :id
                        """)
                .param("id", runId)
                .query(this::mapRun)
                .single();
    }

    @Override
    public List<SyncRunDto> findRecentRuns(int limit) {
        return jdbcClient.sql("""
                        SELECT sr.id, sr.sync_source_id, r.slug AS race_slug, r.name AS race_name,
                               rd.label AS distance_label, ss.provider_key, sr.trigger_type,
                               sr.status, sr.records_processed, sr.message, sr.started_at, sr.finished_at
                        FROM sync_runs sr
                        JOIN sync_sources ss ON ss.id = sr.sync_source_id
                        JOIN race_distances rd ON rd.id = ss.race_distance_id
                        JOIN races r ON r.id = rd.race_id
                        ORDER BY sr.started_at DESC
                        LIMIT :limit
                        """)
                .param("limit", limit)
                .query(this::mapRun)
                .list();
    }

    @Override
    public List<SyncSourceDto> findCompletedSourcesWithoutResults() {
        return jdbcClient.sql(SOURCE_SELECT + """
                        WHERE r.status = 'completed'
                          AND NOT EXISTS (
                              SELECT 1 FROM results res
                              WHERE res.race_distance_id = rd.id
                                AND (res.status = 'finished'
                                     OR (rd.ranking_mode = 'distance' AND res.distance_achieved_km > 0))
                          )
                        ORDER BY
                            CASE
                                WHEN r.slug LIKE 'bgmajor%' OR r.slug LIKE 'sh%' THEN 0
                                WHEN r.slug LIKE 'rt%' THEN 1
                                ELSE 2
                            END ASC,
                            r.start_date DESC
                        """)
                .query(this::mapSource)
                .list();
    }

    @Override
    public List<SyncSourceDto> findNationalityCapableCompletedSources() {
        return jdbcClient.sql(SOURCE_SELECT + """
                        WHERE r.status = 'completed'
                          AND ss.provider_key IN ('my-raceresult', 'mylaps-sporthive', 'pdf-url', 'race-tracking')
                          AND EXISTS (
                              SELECT 1
                              FROM results res
                              JOIN runners run ON run.id = res.runner_id
                              WHERE res.race_distance_id = rd.id
                                AND (run.nationality IS NULL OR run.nationality = '')
                          )
                        ORDER BY
                            CASE
                                WHEN r.slug LIKE 'bgmajor%' OR r.slug LIKE 'sh%' THEN 0
                                WHEN r.slug LIKE 'rt%' THEN 1
                                ELSE 2
                            END ASC,
                            r.start_date DESC
                        """)
                .query(this::mapSource)
                .list();
    }

    private SyncSourceDto mapSource(ResultSet rs, int rowNum) throws SQLException {
        return new SyncSourceDto(
                rs.getObject("id", UUID.class),
                rs.getObject("race_distance_id", UUID.class),
                rs.getString("race_slug"),
                rs.getString("race_name"),
                rs.getString("distance_label"),
                rs.getString("provider_key"),
                rs.getString("source_url"),
                rs.getBoolean("enabled"),
                rs.getInt("poll_interval_seconds"),
                rs.getObject("last_synced_at", OffsetDateTime.class)
        );
    }

    private SyncRunDto mapRun(ResultSet rs, int rowNum) throws SQLException {
        return new SyncRunDto(
                rs.getObject("id", UUID.class),
                rs.getObject("sync_source_id", UUID.class),
                rs.getString("race_slug"),
                rs.getString("race_name"),
                rs.getString("distance_label"),
                rs.getString("provider_key"),
                rs.getString("trigger_type"),
                rs.getString("status"),
                rs.getInt("records_processed"),
                rs.getString("message"),
                rs.getObject("started_at", OffsetDateTime.class),
                rs.getObject("finished_at", OffsetDateTime.class)
        );
    }
}
