package bg.runscore.repository;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.dto.CreateRaceRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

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

    public PostgresRaceRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Race> findRaces(RaceStatus status, RaceSurface surface, String searchQuery) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, slug, name, city, region, start_date, surface, status,
                       organizer_name, website_url, registration_url, timing_source_url
                FROM races
                WHERE 1 = 1
                """);

        Map<String, Object> params = new LinkedHashMap<>();
        if (status != null) {
            sql.append(" AND status = :status");
            params.put("status", status.getDbValue());
        }
        if (surface != null) {
            sql.append(" AND surface = :surface");
            params.put("surface", surface.getDbValue());
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            sql.append(" AND (name ILIKE :q OR city ILIKE :q OR COALESCE(region, '') ILIKE :q)");
            params.put("q", "%" + searchQuery.trim() + "%");
        }

        sql.append("""
                 ORDER BY
                    CASE status
                        WHEN 'live' THEN 0
                        WHEN 'upcoming' THEN 1
                        WHEN 'completed' THEN 2
                        ELSE 3
                    END,
                    CASE WHEN status = 'completed' THEN -EXTRACT(EPOCH FROM start_date)
                         ELSE EXTRACT(EPOCH FROM start_date)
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
                        SELECT id, slug, name, city, region, start_date, surface, status,
                               organizer_name, website_url, registration_url, timing_source_url
                        FROM races
                        WHERE slug = :slug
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
    public Optional<RaceDistance> findDistanceById(UUID distanceId) {
        return jdbcClient.sql("""
                        SELECT id, race_id, label, distance_km, elevation_gain_m, start_time
                        FROM race_distances
                        WHERE id = :id
                        """)
                .param("id", distanceId)
                .query(this::mapDistance)
                .optional();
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

        UUID raceId = jdbcClient.sql("""
                        INSERT INTO races (
                            slug, name, city, region, start_date, surface, status,
                            organizer_name, website_url, registration_url
                        )
                        VALUES (
                            :slug, :name, :city, :region, :startDate, :surface, :status,
                            :organizerName, :websiteUrl, :registrationUrl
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

        return Race.create(
                raceId, slug, request.name().trim(), request.city().trim(), request.region(),
                request.startDate(), surface, status, request.organizerName(),
                request.websiteUrl(), request.registrationUrl(), null, createdDistances
        );
    }

    @Override
    public Map<String, UUID> upsertDiscoveredRace(DiscoveredRace discovered) {
        UUID raceId = jdbcClient.sql("""
                        INSERT INTO races (
                            slug, name, city, region, start_date, surface, status,
                            organizer_name, website_url, registration_url, timing_source_url
                        )
                        VALUES (
                            :slug, :name, :city, :region, :startDate, :surface, :status,
                            :organizerName, :websiteUrl, :registrationUrl, :timingSourceUrl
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
                            updated_at = NOW()
                        RETURNING id
                        """)
                .param("slug", discovered.slug())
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
                .query(UUID.class)
                .single();

        Map<String, UUID> distanceIds = new LinkedHashMap<>();
        for (DiscoveredRace.DiscoveredDistance dist : discovered.distances()) {
            UUID distanceId = jdbcClient.sql("""
                            INSERT INTO race_distances (race_id, label, distance_km, elevation_gain_m, start_time)
                            VALUES (:raceId, :label, :distanceKm, :elevationGainM, :startTime)
                            ON CONFLICT (race_id, label)
                            DO UPDATE SET
                                distance_km = EXCLUDED.distance_km,
                                elevation_gain_m = EXCLUDED.elevation_gain_m,
                                start_time = COALESCE(EXCLUDED.start_time, race_distances.start_time)
                            RETURNING id
                            """)
                    .param("raceId", raceId)
                    .param("label", dist.label())
                    .param("distanceKm", dist.distanceKm())
                    .param("elevationGainM", dist.elevationGainM())
                    .param("startTime", discovered.startDate())
                    .query(UUID.class)
                    .single();
            distanceIds.put(dist.label(), distanceId);
        }
        return distanceIds;
    }

    private Map<UUID, List<RaceDistance>> fetchDistancesGroupedByRace() {
        List<RaceDistance> allDistances = jdbcClient.sql("""
                        SELECT id, race_id, label, distance_km, elevation_gain_m, start_time
                        FROM race_distances
                        ORDER BY distance_km ASC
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
                        SELECT id, race_id, label, distance_km, elevation_gain_m, start_time
                        FROM race_distances
                        WHERE race_id = :raceId
                        ORDER BY distance_km ASC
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
                rs.getString("timing_source_url")
        );
    }

    private RaceDistance mapDistance(ResultSet rs, int rowNum) throws SQLException {
        return new RaceDistance(
                rs.getObject("id", UUID.class),
                rs.getObject("race_id", UUID.class),
                rs.getString("label"),
                rs.getBigDecimal("distance_km"),
                rs.getInt("elevation_gain_m"),
                rs.getObject("start_time", OffsetDateTime.class)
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
            String timingSourceUrl
    ) {
        Race toDomain(List<RaceDistance> distances) {
            return Race.create(
                    id, slug, name, city, region, startDate, surface, status,
                    organizerName, websiteUrl, registrationUrl, timingSourceUrl, distances
            );
        }
    }
}
