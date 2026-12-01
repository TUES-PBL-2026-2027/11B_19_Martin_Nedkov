package bg.runscore.repository;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceSeriesNormalizer;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.dto.CourseRecordDto;
import bg.runscore.dto.CreateRaceRequest;
import bg.runscore.dto.RaceEditionDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PostgresRaceRepository implements RaceRepository {

    private final JdbcClient jdbcClient;
    private final JdbcTemplate jdbcTemplate;

    public PostgresRaceRepository(JdbcClient jdbcClient, JdbcTemplate jdbcTemplate) {
        this.jdbcClient = jdbcClient;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Race> findRaces(RaceStatus status, RaceSurface surface, String searchQuery) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.slug, r.name, r.city, r.region, r.start_date, r.surface, r.status,
                       r.organizer_name, r.website_url, r.registration_url, r.timing_source_url,
                       r.series_id, rs.slug AS series_slug, rs.name AS series_name,
                       COALESCE(r.edition_year, EXTRACT(YEAR FROM r.start_date)::INTEGER) AS edition_year,
                       COALESCE(sc.editions_count, 1) AS editions_count
                FROM races r
                LEFT JOIN race_series rs ON rs.id = r.series_id
                LEFT JOIN (
                    SELECT series_id, COUNT(*)::INTEGER AS editions_count
                    FROM races
                    WHERE series_id IS NOT NULL
                    GROUP BY series_id
                ) sc ON sc.series_id = r.series_id
                WHERE 1 = 1
                """);

        Map<String, Object> params = new LinkedHashMap<>();
        if (status != null) {
            sql.append(" AND r.status = :status");
            params.put("status", status.getDbValue());
        }
        if (surface != null) {
            sql.append(" AND r.surface = :surface");
            params.put("surface", surface.getDbValue());
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            sql.append("""
                     AND (r.name ILIKE :q OR r.city ILIKE :q OR COALESCE(r.region, '') ILIKE :q
                          OR COALESCE(rs.name, '') ILIKE :q OR COALESCE(r.organizer_name, '') ILIKE :q)
                    """);
            params.put("q", "%" + searchQuery.trim() + "%");
        }

        sql.append("""
                 ORDER BY
                    CASE r.status
                        WHEN 'live' THEN 0
                        WHEN 'upcoming' THEN 1
                        WHEN 'completed' THEN 2
                        ELSE 3
                    END,
                    CASE WHEN r.status = 'completed' THEN -EXTRACT(EPOCH FROM r.start_date)
                         ELSE EXTRACT(EPOCH FROM r.start_date)
                    END ASC
                """);

        JdbcClient.StatementSpec spec = jdbcClient.sql(sql.toString());
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            spec = spec.param(entry.getKey(), entry.getValue());
        }

        List<RaceRow> raceRows = spec.query(this::mapRaceRow).list();
        if (raceRows.isEmpty()) {
            return List.of();
        }

        Map<UUID, List<RaceDistance>> distancesByRace = fetchDistancesGroupedByRace();
        return raceRows.stream()
                .map(row -> row.toDomain(distancesByRace.getOrDefault(row.id(), List.of())))
                .toList();
    }

    @Override
    public Optional<Race> findBySlug(String slug) {
        Optional<RaceRow> raceRow = jdbcClient.sql("""
                        SELECT r.id, r.slug, r.name, r.city, r.region, r.start_date, r.surface, r.status,
                               r.organizer_name, r.website_url, r.registration_url, r.timing_source_url,
                               r.series_id, rs.slug AS series_slug, rs.name AS series_name,
                               COALESCE(r.edition_year, EXTRACT(YEAR FROM r.start_date)::INTEGER) AS edition_year,
                               COALESCE(
                                   (SELECT COUNT(*)::INTEGER FROM races r2 WHERE r2.series_id = r.series_id),
                                   1
                               ) AS editions_count
                        FROM races r
                        LEFT JOIN race_series rs ON rs.id = r.series_id
                        WHERE r.slug = :slug
                        """)
                .param("slug", slug)
                .query(this::mapRaceRow)
                .optional();

        return raceRow.map(row -> {
            List<RaceDistance> distances = findDistancesByRaceId(row.id());
            return row.toDomain(distances);
        });
    }

    @Override
    public List<Checkpoint> findCheckpointsByRaceId(UUID raceId) {
        return jdbcClient.sql("""
                        SELECT cp.id, cp.race_distance_id, cp.name, cp.distance_km, cp.order_index
                        FROM checkpoints cp
                        JOIN race_distances rd ON rd.id = cp.race_distance_id
                        WHERE rd.race_id = :raceId
                        ORDER BY rd.distance_km ASC, cp.order_index ASC
                        """)
                .param("raceId", raceId)
                .query(this::mapCheckpoint)
                .list();
    }

    @Override
    public List<RaceEditionDto> findEditionsBySeriesId(UUID seriesId) {
        if (seriesId == null) {
            return List.of();
        }
        return jdbcClient.sql("""
                        SELECT r.id,
                               r.slug,
                               r.name,
                               COALESCE(r.edition_year, EXTRACT(YEAR FROM r.start_date)::INTEGER) AS edition_year,
                               r.start_date,
                               r.status,
                               COUNT(res.id) FILTER (
                                   WHERE res.status = 'finished'
                                      OR (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0)
                               )::INTEGER AS finishers_count
                        FROM races r
                        LEFT JOIN race_distances rd ON rd.race_id = r.id
                        LEFT JOIN results res ON res.race_distance_id = rd.id
                        WHERE r.series_id = :seriesId
                        GROUP BY r.id
                        ORDER BY r.start_date DESC
                        """)
                .param("seriesId", seriesId)
                .query((rs, rowNum) -> new RaceEditionDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getInt("edition_year"),
                        rs.getObject("start_date", OffsetDateTime.class),
                        rs.getString("status"),
                        rs.getInt("finishers_count")
                ))
                .list();
    }

    @Override
    public List<CourseRecordDto> findCourseRecordsBySeriesId(UUID seriesId) {
        if (seriesId == null) {
            return List.of();
        }
        return jdbcClient.sql("""
                        SELECT DISTINCT ON (ROUND(rd.distance_km, 1), run.gender)
                               rd.label AS distance_label,
                               rd.distance_km,
                               run.gender,
                               run.slug AS runner_slug,
                               CASE WHEN run.is_hidden THEN 'Hidden Runner' ELSE run.full_name END AS runner_name,
                               format_duration_ms(res.finish_time_ms) AS finish_time_formatted,
                               format_pace_per_km(res.finish_time_ms, rd.distance_km) AS pace_per_km,
                               COALESCE(r.edition_year, EXTRACT(YEAR FROM r.start_date)::INTEGER) AS edition_year,
                               r.slug AS race_slug
                        FROM races r
                        JOIN race_distances rd ON rd.race_id = r.id
                        JOIN results res ON res.race_distance_id = rd.id
                        JOIN runners run ON run.id = res.runner_id
                        WHERE r.series_id = :seriesId
                          AND rd.ranking_mode = 'time'
                          AND res.status = 'finished'
                          AND res.finish_time_ms IS NOT NULL
                          AND run.gender IN ('M', 'F')
                        ORDER BY ROUND(rd.distance_km, 1) ASC, run.gender ASC, res.finish_time_ms ASC
                        """)
                .param("seriesId", seriesId)
                .query((rs, rowNum) -> new CourseRecordDto(
                        rs.getString("distance_label"),
                        rs.getBigDecimal("distance_km"),
                        rs.getString("gender"),
                        rs.getString("runner_slug"),
                        rs.getString("runner_name"),
                        rs.getString("finish_time_formatted"),
                        rs.getString("pace_per_km"),
                        rs.getInt("edition_year"),
                        rs.getString("race_slug")
                ))
                .list();
    }

    @Override
    public Optional<RaceDistance> findDistanceById(UUID distanceId) {
        return jdbcClient.sql("""
                        SELECT id, race_id, label, distance_km, elevation_gain_m, start_time, ranking_mode, duration_minutes
                        FROM race_distances
                        WHERE id = :id
                        """)
                .param("id", distanceId)
                .query(this::mapDistance)
                .optional();
    }

    @Override
    public boolean hasFinishedResults(UUID raceDistanceId) {
        Boolean exists = jdbcClient.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM results res
                            JOIN race_distances rd ON rd.id = res.race_distance_id
                            WHERE res.race_distance_id = :distanceId
                              AND (res.status = 'finished'
                                   OR (rd.ranking_mode = 'distance' AND res.distance_achieved_km IS NOT NULL AND res.distance_achieved_km > 0))
                        )
                        """)
                .param("distanceId", raceDistanceId)
                .query(Boolean.class)
                .single();
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public Optional<Checkpoint> findCheckpointById(UUID checkpointId) {
        return jdbcClient.sql("""
                        SELECT id, race_distance_id, name, distance_km, order_index
                        FROM checkpoints
                        WHERE id = :id
                        """)
                .param("id", checkpointId)
                .query(this::mapCheckpoint)
                .optional();
    }

    @Override
    public Race createRace(String slug, CreateRaceRequest request) {
        RaceSurface surface = RaceSurface.fromDbValue(request.surface());
        RaceStatus status = (request.status() == null || request.status().isBlank())
                ? RaceStatus.UPCOMING
                : RaceStatus.fromDbValue(request.status());
        int editionYear = request.startDate().getYear();
        RaceSeriesNormalizer.SeriesIdentity series = RaceSeriesNormalizer.deriveSeries(request.name(), slug);
        UUID seriesId = upsertRaceSeries(
                series.slug(), series.name(), request.city().trim(), request.region(),
                surface, request.organizerName(), request.websiteUrl()
        );

        UUID raceId = jdbcClient.sql("""
                        INSERT INTO races (
                            slug, name, city, region, start_date, surface, status,
                            organizer_name, website_url, registration_url, series_id, edition_year
                        )
                        VALUES (
                            :slug, :name, :city, :region, :startDate, :surface, :status,
                            :organizerName, :websiteUrl, :registrationUrl, :seriesId, :editionYear
                        )
                        RETURNING id
                        """)
                .param("slug", slug)
                .param("name", request.name().trim())
                .param("city", request.city().trim())
                .param("region", request.region(), Types.VARCHAR)
                .param("startDate", request.startDate())
                .param("surface", surface.getDbValue())
                .param("status", status.getDbValue())
                .param("organizerName", request.organizerName(), Types.VARCHAR)
                .param("websiteUrl", request.websiteUrl(), Types.VARCHAR)
                .param("registrationUrl", request.registrationUrl(), Types.VARCHAR)
                .param("seriesId", seriesId)
                .param("editionYear", editionYear)
                .query(UUID.class)
                .single();

        List<RaceDistance> createdDistances = new ArrayList<>();
        for (CreateRaceRequest.DistanceInput d : request.distances()) {
            UUID distanceId = jdbcClient.sql("""
                            INSERT INTO race_distances (race_id, label, distance_km, elevation_gain_m, start_time)
                            VALUES (:raceId, :label, :distanceKm, :elevationGainM, :startTime)
                            RETURNING id
                            """)
                    .param("raceId", raceId)
                    .param("label", d.label().trim())
                    .param("distanceKm", d.distanceKm())
                    .param("elevationGainM", d.elevationGainM())
                    .param("startTime", request.startDate())
                    .query(UUID.class)
                    .single();

            // Create a default Finish checkpoint so DIY live timing works immediately for new races
            jdbcClient.sql("""
                            INSERT INTO checkpoints (race_distance_id, name, distance_km, order_index)
                            VALUES (:distanceId, 'Финал', :distanceKm, 1)
                            """)
                    .param("distanceId", distanceId)
                    .param("distanceKm", d.distanceKm())
                    .update();

            createdDistances.add(new RaceDistance(
                    distanceId, raceId, d.label().trim(), d.distanceKm(), d.elevationGainM(), request.startDate()
            ));
        }

        int editionsCount = countSeriesEditions(seriesId);
        return Race.create(
                raceId, slug, request.name().trim(), request.city().trim(), request.region(),
                request.startDate(), surface, status, request.organizerName(),
                request.websiteUrl(), request.registrationUrl(), null, createdDistances,
                seriesId, series.slug(), series.name(), editionYear, editionsCount
        );
    }

    @Override
    public Map<String, UUID> upsertDiscoveredRace(DiscoveredRace discovered) {
        int editionYear = discovered.startDate().getYear();
        RaceSeriesNormalizer.SeriesIdentity series = RaceSeriesNormalizer.deriveSeries(
                discovered.name(), discovered.slug()
        );
        UUID seriesId = upsertRaceSeries(
                series.slug(), series.name(), discovered.city(), discovered.region(),
                discovered.surface(), discovered.organizerName(), discovered.websiteUrl()
        );

        // Guard against duplicate races when a title cleanup changes the slug for the same timing_source_url
        // or when two discovery sources (e.g. Kalendar Byagane + Tracksport) report the same series on the same date.
        String targetSlug = discovered.slug();
        if (discovered.timingSourceUrl() != null && !discovered.timingSourceUrl().isBlank()) {
            Optional<String> existingSlug = jdbcClient.sql("""
                            SELECT slug FROM races
                            WHERE timing_source_url = :timingSourceUrl
                            ORDER BY updated_at DESC
                            LIMIT 1
                            """)
                    .param("timingSourceUrl", discovered.timingSourceUrl())
                    .query(String.class)
                    .optional();
            if (existingSlug.isPresent()) {
                targetSlug = existingSlug.get();
            }
        }
        if (targetSlug.equals(discovered.slug()) && seriesId != null) {
            Optional<String> sameDayEditionSlug = jdbcClient.sql("""
                            SELECT slug FROM races
                            WHERE series_id = :seriesId
                              AND ABS(EXTRACT(EPOCH FROM (start_date - :startDate))) <= 172800
                            ORDER BY CASE WHEN slug LIKE 'kb%' THEN 1 ELSE 0 END ASC, updated_at DESC
                            LIMIT 1
                            """)
                    .param("seriesId", seriesId)
                    .param("startDate", discovered.startDate())
                    .query(String.class)
                    .optional();
            if (sameDayEditionSlug.isPresent()) {
                String existing = sameDayEditionSlug.get();
                // If a real timing provider already created this edition, never let passive kb* calendar stub overwrite it
                if (discovered.slug().startsWith("kb") && !existing.startsWith("kb")) {
                    Map<String, UUID> existingDists = new LinkedHashMap<>();
                    jdbcClient.sql("""
                                    SELECT rd.label, rd.id
                                    FROM race_distances rd
                                    JOIN races r ON r.id = rd.race_id
                                    WHERE r.slug = :slug
                                    """)
                            .param("slug", existing)
                            .query((rs, rowNum) -> {
                                existingDists.put(rs.getString("label"), rs.getObject("id", UUID.class));
                                return null;
                            })
                            .list();
                    return existingDists;
                }
                targetSlug = existing;
            }
        }

        UUID raceId = jdbcClient.sql("""
                        INSERT INTO races (
                            slug, name, city, region, start_date, surface, status,
                            organizer_name, website_url, registration_url, timing_source_url,
                            series_id, edition_year
                        )
                        VALUES (
                            :slug, :name, :city, :region, :startDate, :surface, :status,
                            :organizerName, :websiteUrl, :registrationUrl, :timingSourceUrl,
                            :seriesId, :editionYear
                        )
                        ON CONFLICT (slug)
                        DO UPDATE SET
                            name = EXCLUDED.name,
                            city = EXCLUDED.city,
                            region = COALESCE(EXCLUDED.region, races.region),
                            start_date = EXCLUDED.start_date,
                            surface = EXCLUDED.surface,
                            status = EXCLUDED.status,
                            organizer_name = COALESCE(EXCLUDED.organizer_name, races.organizer_name),
                            website_url = COALESCE(EXCLUDED.website_url, races.website_url),
                            registration_url = COALESCE(EXCLUDED.registration_url, races.registration_url),
                            timing_source_url = COALESCE(EXCLUDED.timing_source_url, races.timing_source_url),
                            series_id = COALESCE(EXCLUDED.series_id, races.series_id),
                            edition_year = COALESCE(EXCLUDED.edition_year, races.edition_year),
                            updated_at = NOW()
                        RETURNING id
                        """)
                .param("slug", targetSlug)
                .param("name", discovered.name())
                .param("city", discovered.city())
                .param("region", discovered.region(), Types.VARCHAR)
                .param("startDate", discovered.startDate())
                .param("surface", discovered.surface().getDbValue())
                .param("status", discovered.status().getDbValue())
                .param("organizerName", discovered.organizerName(), Types.VARCHAR)
                .param("websiteUrl", discovered.websiteUrl(), Types.VARCHAR)
                .param("registrationUrl", discovered.registrationUrl(), Types.VARCHAR)
                .param("timingSourceUrl", discovered.timingSourceUrl(), Types.VARCHAR)
                .param("seriesId", seriesId)
                .param("editionYear", editionYear)
                .query(UUID.class)
                .single();

        Map<String, UUID> distanceIds = new LinkedHashMap<>();
        for (DiscoveredRace.DiscoveredDistance dist : discovered.distances()) {
            String rankingMode = (dist.rankingMode() != null && !dist.rankingMode().isBlank())
                    ? dist.rankingMode()
                    : RaceDistance.RANKING_TIME;
            UUID distanceId = jdbcClient.sql("""
                            INSERT INTO race_distances (
                                race_id, label, distance_km, elevation_gain_m, start_time, ranking_mode, duration_minutes
                            )
                            VALUES (
                                :raceId, :label, :distanceKm, :elevationGainM, :startTime, :rankingMode, :durationMinutes
                            )
                            ON CONFLICT (race_id, label)
                            DO UPDATE SET
                                distance_km = EXCLUDED.distance_km,
                                elevation_gain_m = EXCLUDED.elevation_gain_m,
                                start_time = COALESCE(EXCLUDED.start_time, race_distances.start_time),
                                ranking_mode = EXCLUDED.ranking_mode,
                                duration_minutes = COALESCE(EXCLUDED.duration_minutes, race_distances.duration_minutes)
                            RETURNING id
                            """)
                    .param("raceId", raceId)
                    .param("label", dist.label())
                    .param("distanceKm", dist.distanceKm())
                    .param("elevationGainM", dist.elevationGainM())
                    .param("startTime", discovered.startDate())
                    .param("rankingMode", rankingMode)
                    .param("durationMinutes", dist.durationMinutes(), Types.INTEGER)
                    .query(UUID.class)
                    .single();
            distanceIds.put(dist.label(), distanceId);
        }

        boolean hasAuthoritativeFeeds = discovered.status() == RaceStatus.COMPLETED
                && discovered.distances().stream().anyMatch(d -> d.feedSourceUrl() != null
                        && (d.feedSourceUrl().contains("#contest=")
                        || d.feedSourceUrl().contains("#dist=")
                        || d.feedSourceUrl().contains("tracksport.live")));
        if (hasAuthoritativeFeeds && !distanceIds.isEmpty()) {
            boolean hasScopedFeed = discovered.distances().stream().anyMatch(d -> d.feedSourceUrl() != null
                    && (d.feedSourceUrl().contains("#contest=") || d.feedSourceUrl().contains("#dist=")));
            UUID[] activeIds = distanceIds.values().toArray(UUID[]::new);
            jdbcTemplate.update((Connection conn) -> {
                String sql = hasScopedFeed
                        ? """
                          DELETE FROM race_distances rd
                          WHERE rd.race_id = ?
                            AND NOT (rd.id = ANY(?))
                            AND (
                                NOT EXISTS (SELECT 1 FROM sync_sources ss WHERE ss.race_distance_id = rd.id)
                                OR EXISTS (
                                    SELECT 1 FROM sync_sources ss
                                    WHERE ss.race_distance_id = rd.id
                                      AND COALESCE(ss.source_url, '') NOT LIKE '%#contest=%'
                                      AND COALESCE(ss.source_url, '') NOT LIKE '%#dist=%'
                                )
                            )
                          """
                        : """
                          DELETE FROM race_distances rd
                          WHERE rd.race_id = ?
                            AND NOT (rd.id = ANY(?))
                            AND NOT EXISTS (SELECT 1 FROM sync_sources ss WHERE ss.race_distance_id = rd.id)
                          """;
                PreparedStatement ps = conn.prepareStatement(sql);
                ps.setObject(1, raceId);
                Array arr = conn.createArrayOf("uuid", activeIds);
                ps.setArray(2, arr);
                return ps;
            });
        }
        return distanceIds;
    }

    @Override
    public void reconcileRaceSeries() {
        List<RaceRow> existingRaces = jdbcClient.sql("""
                        SELECT r.id, r.slug, r.name, r.city, r.region, r.start_date, r.surface, r.status,
                               r.organizer_name, r.website_url, r.registration_url, r.timing_source_url,
                               r.series_id, NULL::TEXT AS series_slug, NULL::TEXT AS series_name,
                               COALESCE(r.edition_year, EXTRACT(YEAR FROM r.start_date)::INTEGER) AS edition_year,
                               1 AS editions_count
                        FROM races r
                        """)
                .query(this::mapRaceRow)
                .list();

        for (RaceRow race : existingRaces) {
            RaceSeriesNormalizer.SeriesIdentity series = RaceSeriesNormalizer.deriveSeries(race.name(), race.slug());
            UUID seriesId = upsertRaceSeries(
                    series.slug(), series.name(), race.city(), race.region(),
                    race.surface(), race.organizerName(), race.websiteUrl()
            );
            jdbcClient.sql("""
                            UPDATE races
                            SET series_id = :seriesId,
                                edition_year = COALESCE(edition_year, :editionYear)
                            WHERE id = :raceId
                              AND (series_id IS DISTINCT FROM :seriesId OR edition_year IS NULL)
                            """)
                    .param("seriesId", seriesId)
                    .param("editionYear", race.startDate().getYear())
                    .param("raceId", race.id())
                    .update();
        }

        jdbcClient.sql("""
                        DELETE FROM race_series rs
                        WHERE NOT EXISTS (SELECT 1 FROM races r WHERE r.series_id = rs.id)
                        """)
                .update();
    }

    private UUID upsertRaceSeries(
            String seriesSlug,
            String seriesName,
            String city,
            String region,
            RaceSurface surface,
            String organizerName,
            String websiteUrl
    ) {
        return jdbcClient.sql("""
                        INSERT INTO race_series (slug, name, city, region, surface, organizer_name, website_url)
                        VALUES (:slug, :name, :city, :region, :surface, :organizerName, :websiteUrl)
                        ON CONFLICT (slug)
                        DO UPDATE SET
                            name = EXCLUDED.name,
                            city = COALESCE(NULLIF(EXCLUDED.city, ''), race_series.city),
                            region = COALESCE(EXCLUDED.region, race_series.region),
                            surface = EXCLUDED.surface,
                            organizer_name = COALESCE(EXCLUDED.organizer_name, race_series.organizer_name),
                            website_url = COALESCE(EXCLUDED.website_url, race_series.website_url),
                            updated_at = NOW()
                        RETURNING id
                        """)
                .param("slug", seriesSlug)
                .param("name", seriesName)
                .param("city", city)
                .param("region", region, Types.VARCHAR)
                .param("surface", surface.getDbValue())
                .param("organizerName", organizerName, Types.VARCHAR)
                .param("websiteUrl", websiteUrl, Types.VARCHAR)
                .query(UUID.class)
                .single();
    }

    private int countSeriesEditions(UUID seriesId) {
        if (seriesId == null) return 1;
        Integer count = jdbcClient.sql("SELECT COUNT(*)::INTEGER FROM races WHERE series_id = :seriesId")
                .param("seriesId", seriesId)
                .query(Integer.class)
                .single();
        return count != null ? count : 1;
    }

    private Map<UUID, List<RaceDistance>> fetchDistancesGroupedByRace() {
        List<RaceDistance> allDistances = jdbcClient.sql("""
                        SELECT id, race_id, label, distance_km, elevation_gain_m, start_time, ranking_mode, duration_minutes
                        FROM race_distances
                        ORDER BY CASE WHEN ranking_mode = 'distance' THEN 1 ELSE 0 END,
                                 COALESCE(duration_minutes, 0) DESC,
                                 distance_km ASC
                        """)
                .query(this::mapDistance)
                .list();

        Map<UUID, List<RaceDistance>> grouped = new HashMap<>();
        for (RaceDistance distance : allDistances) {
            grouped.computeIfAbsent(distance.getRaceId(), k -> new ArrayList<>()).add(distance);
        }
        return grouped;
    }

    private List<RaceDistance> findDistancesByRaceId(UUID raceId) {
        return jdbcClient.sql("""
                        SELECT id, race_id, label, distance_km, elevation_gain_m, start_time, ranking_mode, duration_minutes
                        FROM race_distances
                        WHERE race_id = :raceId
                        ORDER BY CASE WHEN ranking_mode = 'distance' THEN 1 ELSE 0 END,
                                 COALESCE(duration_minutes, 0) DESC,
                                 distance_km ASC
                        """)
                .param("raceId", raceId)
                .query(this::mapDistance)
                .list();
    }

    private RaceRow mapRaceRow(ResultSet rs, int rowNum) throws SQLException {
        return new RaceRow(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("city"),
                rs.getString("region"),
                rs.getObject("start_date", OffsetDateTime.class),
                RaceSurface.fromDbValue(rs.getString("surface")),
                RaceStatus.fromDbValue(rs.getString("status")),
                rs.getString("organizer_name"),
                rs.getString("website_url"),
                rs.getString("registration_url"),
                rs.getString("timing_source_url"),
                rs.getObject("series_id", UUID.class),
                rs.getString("series_slug"),
                rs.getString("series_name"),
                rs.getInt("edition_year"),
                rs.getInt("editions_count")
        );
    }

    private RaceDistance mapDistance(ResultSet rs, int rowNum) throws SQLException {
        Object dur = rs.getObject("duration_minutes");
        Integer durationMinutes = dur != null ? ((Number) dur).intValue() : null;
        return new RaceDistance(
                rs.getObject("id", UUID.class),
                rs.getObject("race_id", UUID.class),
                rs.getString("label"),
                rs.getBigDecimal("distance_km"),
                rs.getInt("elevation_gain_m"),
                rs.getObject("start_time", OffsetDateTime.class),
                rs.getString("ranking_mode"),
                durationMinutes
        );
    }

    private Checkpoint mapCheckpoint(ResultSet rs, int rowNum) throws SQLException {
        return new Checkpoint(
                rs.getObject("id", UUID.class),
                rs.getObject("race_distance_id", UUID.class),
                rs.getString("name"),
                rs.getBigDecimal("distance_km"),
                rs.getInt("order_index")
        );
    }

    private record RaceRow(
            UUID id,
            String slug,
            String name,
            String city,
            String region,
            OffsetDateTime startDate,
            RaceSurface surface,
            RaceStatus status,
            String organizerName,
            String websiteUrl,
            String registrationUrl,
            String timingSourceUrl,
            UUID seriesId,
            String seriesSlug,
            String seriesName,
            int editionYear,
            int editionsCount
    ) {
        Race toDomain(List<RaceDistance> distances) {
            return Race.create(
                    id, slug, name, city, region, startDate, surface, status,
                    organizerName, websiteUrl, registrationUrl, timingSourceUrl, distances,
                    seriesId, seriesSlug, seriesName, editionYear, editionsCount
            );
        }
    }
}
