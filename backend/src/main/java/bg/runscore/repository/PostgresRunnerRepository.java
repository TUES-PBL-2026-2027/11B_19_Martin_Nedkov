package bg.runscore.repository;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PostgresRunnerRepository implements RunnerRepository {

    private static final String RUNNER_COLUMNS = """
            id, slug, full_name, normalized_name, gender, birth_year,
            city, club, bio, is_hidden, user_id, claimed_at, strava_athlete_id, strava_connected_at
            """;

    private final JdbcClient jdbcClient;

    public PostgresRunnerRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Runner> searchRunners(String query, String normalizedQuery) {
        if (query == null || query.isBlank()) {
            return jdbcClient.sql("SELECT " + RUNNER_COLUMNS + " FROM runners ORDER BY full_name ASC LIMIT 60")
                    .query(this::mapRunner)
                    .list();
        }

        return jdbcClient.sql("SELECT " + RUNNER_COLUMNS + """
                        FROM runners
                        WHERE is_hidden = FALSE
                          AND (
                              full_name ILIKE :rawPattern
                              OR normalized_name ILIKE :normPattern
                              OR COALESCE(club, '') ILIKE :rawPattern
                              OR COALESCE(city, '') ILIKE :rawPattern
                          )
                        ORDER BY full_name ASC
                        LIMIT 60
                        """)
                .param("rawPattern", "%" + query.trim() + "%")
                .param("normPattern", "%" + normalizedQuery + "%")
                .query(this::mapRunner)
                .list();
    }

    @Override
    public Optional<Runner> findBySlug(String slug) {
        return jdbcClient.sql("SELECT " + RUNNER_COLUMNS + " FROM runners WHERE slug = :slug")
                .param("slug", slug)
                .query(this::mapRunner)
                .optional();
    }

    @Override
    public Optional<Runner> findByUserId(UUID userId) {
        return jdbcClient.sql("SELECT " + RUNNER_COLUMNS + " FROM runners WHERE user_id = :userId")
                .param("userId", userId)
                .query(this::mapRunner)
                .optional();
    }

    @Override
    public Optional<Runner> findByNormalizedNameAndBirthYear(String normalizedName, Integer birthYear) {
        if (birthYear != null) {
            Optional<Runner> exact = jdbcClient.sql(
                            "SELECT " + RUNNER_COLUMNS + " FROM runners WHERE normalized_name = :normalizedName AND birth_year = :birthYear LIMIT 1"
                    )
                    .param("normalizedName", normalizedName)
                    .param("birthYear", birthYear)
                    .query(this::mapRunner)
                    .optional();
            if (exact.isPresent()) {
                return exact;
            }
        }
        return jdbcClient.sql(
                        "SELECT " + RUNNER_COLUMNS + " FROM runners WHERE normalized_name = :normalizedName LIMIT 1"
                )
                .param("normalizedName", normalizedName)
                .query(this::mapRunner)
                .optional();
    }

    @Override
    public Runner createRunner(
            String slug,
            String fullName,
            String normalizedName,
            Gender gender,
            Integer birthYear,
            String city,
            String club,
            String bio,
            UUID userId
    ) {
        UUID id = jdbcClient.sql("""
                        INSERT INTO runners (
                            slug, full_name, normalized_name, gender, birth_year,
                            city, club, bio, user_id, claimed_at
                        )
                        VALUES (
                            :slug, :fullName, :normalizedName, :gender, :birthYear,
                            :city, :club, :bio, :userId, :claimedAt
                        )
                        RETURNING id
                        """)
                .param("slug", slug)
                .param("fullName", fullName)
                .param("normalizedName", normalizedName)
                .param("gender", gender.getDbValue())
                .param("birthYear", birthYear, Types.INTEGER)
                .param("city", city, Types.VARCHAR)
                .param("club", club, Types.VARCHAR)
                .param("bio", bio, Types.VARCHAR)
                .param("userId", userId, Types.OTHER)
                .param("claimedAt", userId != null ? OffsetDateTime.now() : null, Types.TIMESTAMP_WITH_TIMEZONE)
                .query(UUID.class)
                .single();

        return new Runner(
                id, slug, fullName, normalizedName, gender, birthYear, city, club, bio,
                false, userId, userId != null ? OffsetDateTime.now() : null, null, null
        );
    }

    @Override
    public boolean claimRunner(UUID runnerId, UUID userId) {
        int updated = jdbcClient.sql("""
                        UPDATE runners
                        SET user_id = :userId,
                            claimed_at = NOW(),
                            updated_at = NOW()
                        WHERE id = :runnerId
                          AND user_id IS NULL
                        """)
                .param("userId", userId)
                .param("runnerId", runnerId)
                .update();
        return updated > 0;
    }

    @Override
    public void updateProfile(UUID runnerId, Integer birthYear, String city, String club, String bio) {
        jdbcClient.sql("""
                        UPDATE runners
                        SET birth_year = :birthYear,
                            city = :city,
                            club = :club,
                            bio = :bio,
                            updated_at = NOW()
                        WHERE id = :id
                        """)
                .param("birthYear", birthYear, Types.INTEGER)
                .param("city", city, Types.VARCHAR)
                .param("club", club, Types.VARCHAR)
                .param("bio", bio, Types.VARCHAR)
                .param("id", runnerId)
                .update();
    }

    @Override
    public void updatePrivacy(UUID runnerId, boolean hidden) {
        jdbcClient.sql("UPDATE runners SET is_hidden = :hidden, updated_at = NOW() WHERE id = :id")
                .param("hidden", hidden)
                .param("id", runnerId)
                .update();
    }

    @Override
    public List<RunnerPbDto> findOfficialRacePersonalBests(UUID runnerId) {
        return jdbcClient.sql("""
                        SELECT distance_km, distance_label, pb_time_ms, pb_formatted,
                               pb_pace_per_km, race_name, achieved_on
                        FROM v_runner_pbs
                        WHERE runner_id = :runnerId
                        ORDER BY distance_km ASC
                        """)
                .param("runnerId", runnerId)
                .query((rs, rowNum) -> new RunnerPbDto(
                        null,
                        rs.getBigDecimal("distance_km"),
                        rs.getString("distance_label"),
                        rs.getLong("pb_time_ms"),
                        rs.getString("pb_formatted"),
                        rs.getString("pb_pace_per_km"),
                        rs.getString("race_name"),
                        rs.getObject("achieved_on", OffsetDateTime.class),
                        VerificationSource.OFFICIAL_RACE.getDbValue(),
                        null
                ))
                .list();
    }

    @Override
    public List<RunnerPbDto> findCustomPersonalRecords(UUID runnerId) {
        return jdbcClient.sql("""
                        SELECT id, distance_km, distance_label, time_ms, achieved_date,
                               event_name, verification_source, proof_url
                        FROM personal_records
                        WHERE runner_id = :runnerId
                        ORDER BY distance_km ASC, time_ms ASC
                        """)
                .param("runnerId", runnerId)
                .query((rs, rowNum) -> {
                    BigDecimal distKm = rs.getBigDecimal("distance_km");
                    long timeMs = rs.getLong("time_ms");
                    RaceTime raceTime = RaceTime.ofMillis(timeMs);
                    LocalDate achievedDate = rs.getObject("achieved_date", LocalDate.class);
                    return new RunnerPbDto(
                            rs.getObject("id", UUID.class),
                            distKm,
                            rs.getString("distance_label"),
                            timeMs,
                            raceTime.formatClock(),
                            raceTime.formatPacePerKm(distKm),
                            rs.getString("event_name"),
                            achievedDate.atStartOfDay().atOffset(ZoneOffset.UTC),
                            rs.getString("verification_source"),
                            rs.getString("proof_url")
                    );
                })
                .list();
    }

    @Override
    public RunnerPbDto insertPersonalRecord(
            UUID runnerId,
            String distanceLabel,
            BigDecimal distanceKm,
            long timeMs,
            LocalDate achievedDate,
            String eventName,
            VerificationSource source,
            String proofUrl,
            String externalActivityId
    ) {
        UUID id;
        if (externalActivityId != null && !externalActivityId.isBlank()) {
            id = jdbcClient.sql("""
                            INSERT INTO personal_records (
                                runner_id, distance_label, distance_km, time_ms,
                                achieved_date, event_name, verification_source,
                                proof_url, external_activity_id
                            )
                            VALUES (
                                :runnerId, :distanceLabel, :distanceKm, :timeMs,
                                :achievedDate, :eventName, :verificationSource,
                                :proofUrl, :externalActivityId
                            )
                            ON CONFLICT (runner_id, verification_source, external_activity_id)
                            DO UPDATE SET
                                distance_label = EXCLUDED.distance_label,
                                distance_km = EXCLUDED.distance_km,
                                time_ms = EXCLUDED.time_ms,
                                achieved_date = EXCLUDED.achieved_date,
                                event_name = EXCLUDED.event_name,
                                proof_url = EXCLUDED.proof_url
                            RETURNING id
                            """)
                    .param("runnerId", runnerId)
                    .param("distanceLabel", distanceLabel)
                    .param("distanceKm", distanceKm)
                    .param("timeMs", timeMs)
                    .param("achievedDate", achievedDate)
                    .param("eventName", eventName, Types.VARCHAR)
                    .param("verificationSource", source.getDbValue())
                    .param("proofUrl", proofUrl, Types.VARCHAR)
                    .param("externalActivityId", externalActivityId)
                    .query(UUID.class)
                    .single();
        } else {
            id = jdbcClient.sql("""
                            INSERT INTO personal_records (
                                runner_id, distance_label, distance_km, time_ms,
                                achieved_date, event_name, verification_source, proof_url
                            )
                            VALUES (
                                :runnerId, :distanceLabel, :distanceKm, :timeMs,
                                :achievedDate, :eventName, :verificationSource, :proofUrl
                            )
                            RETURNING id
                            """)
                    .param("runnerId", runnerId)
                    .param("distanceLabel", distanceLabel)
                    .param("distanceKm", distanceKm)
                    .param("timeMs", timeMs)
                    .param("achievedDate", achievedDate)
                    .param("eventName", eventName, Types.VARCHAR)
                    .param("verificationSource", source.getDbValue())
                    .param("proofUrl", proofUrl, Types.VARCHAR)
                    .query(UUID.class)
                    .single();
        }

        RaceTime raceTime = RaceTime.ofMillis(timeMs);
        return new RunnerPbDto(
                id,
                distanceKm,
                distanceLabel,
                timeMs,
                raceTime.formatClock(),
                raceTime.formatPacePerKm(distanceKm),
                eventName,
                achievedDate.atStartOfDay().atOffset(ZoneOffset.UTC),
                source.getDbValue(),
                proofUrl
        );
    }

    @Override
    public boolean deletePersonalRecord(UUID runnerId, UUID recordId) {
        int deleted = jdbcClient.sql("""
                        DELETE FROM personal_records
                        WHERE id = :recordId AND runner_id = :runnerId
                        """)
                .param("recordId", recordId)
                .param("runnerId", runnerId)
                .update();
        return deleted > 0;
    }

    @Override
    public List<RunnerHistoryDto> findRaceHistory(UUID runnerId) {
        return jdbcClient.sql("""
                        SELECT race_slug, race_name, start_date, distance_label, distance_km,
                               bib_number, status, finish_time_formatted, pace_per_km,
                               overall_rank, gender_rank, category
                        FROM v_race_leaderboard
                        WHERE runner_id = :runnerId
                          AND start_date >= NOW() - INTERVAL '3 years'
                        ORDER BY start_date DESC
                        """)
                .param("runnerId", runnerId)
                .query((rs, rowNum) -> new RunnerHistoryDto(
                        rs.getString("race_slug"),
                        rs.getString("race_name"),
                        rs.getObject("start_date", OffsetDateTime.class),
                        rs.getString("distance_label"),
                        rs.getBigDecimal("distance_km"),
                        rs.getString("bib_number"),
                        rs.getString("status"),
                        rs.getString("finish_time_formatted"),
                        rs.getString("pace_per_km"),
                        toNullableInt(rs, "overall_rank"),
                        toNullableInt(rs, "gender_rank"),
                        rs.getString("category")
                ))
                .list();
    }

    @Override
    public List<FinishedResultRow> findFinishedResultsLastYears(int years) {
        return jdbcClient.sql("""
                        SELECT
                            run.id AS runner_id,
                            run.slug AS runner_slug,
                            run.full_name AS runner_name,
                            run.gender,
                            run.club,
                            run.city,
                            ra.slug AS race_slug,
                            ra.name AS race_name,
                            ra.start_date,
                            ra.surface,
                            rd.label AS distance_label,
                            rd.distance_km,
                            rd.elevation_gain_m,
                            res.finish_time_ms,
                            format_duration_ms(res.finish_time_ms) AS finish_time_formatted,
                            format_pace_per_km(res.finish_time_ms, rd.distance_km) AS pace_per_km
                        FROM results res
                        JOIN race_distances rd ON rd.id = res.race_distance_id
                        JOIN races ra ON ra.id = rd.race_id
                        JOIN runners run ON run.id = res.runner_id
                        WHERE res.status = 'finished'
                          AND res.finish_time_ms IS NOT NULL
                          AND run.is_hidden = FALSE
                          AND ra.start_date >= NOW() - make_interval(years => :years)
                        ORDER BY ra.start_date DESC
                        """)
                .param("years", Math.max(1, years))
                .query((rs, rowNum) -> new FinishedResultRow(
                        rs.getObject("runner_id", UUID.class),
                        rs.getString("runner_slug"),
                        rs.getString("runner_name"),
                        rs.getString("gender"),
                        rs.getString("club"),
                        rs.getString("city"),
                        rs.getString("race_slug"),
                        rs.getString("race_name"),
                        rs.getObject("start_date", OffsetDateTime.class),
                        rs.getString("surface"),
                        rs.getString("distance_label"),
                        rs.getBigDecimal("distance_km"),
                        rs.getInt("elevation_gain_m"),
                        rs.getLong("finish_time_ms"),
                        rs.getString("finish_time_formatted"),
                        rs.getString("pace_per_km")
                ))
                .list();
    }

    @Override
    public void saveStravaTokens(
            UUID runnerId,
            long stravaAthleteId,
            String accessToken,
            String refreshToken,
            OffsetDateTime expiresAt
    ) {
        jdbcClient.sql("""
                        UPDATE runners
                        SET strava_athlete_id = :athleteId,
                            strava_access_token = :accessToken,
                            strava_refresh_token = :refreshToken,
                            strava_token_expires_at = :expiresAt,
                            strava_connected_at = COALESCE(strava_connected_at, NOW()),
                            updated_at = NOW()
                        WHERE id = :runnerId
                        """)
                .param("athleteId", stravaAthleteId)
                .param("accessToken", accessToken)
                .param("refreshToken", refreshToken)
                .param("expiresAt", expiresAt)
                .param("runnerId", runnerId)
                .update();
    }

    @Override
    public Optional<StravaTokenRecord> findStravaTokens(UUID runnerId) {
        return jdbcClient.sql("""
                        SELECT strava_athlete_id, strava_access_token, strava_refresh_token, strava_token_expires_at
                        FROM runners
                        WHERE id = :runnerId AND strava_athlete_id IS NOT NULL
                        """)
                .param("runnerId", runnerId)
                .query((rs, rowNum) -> new StravaTokenRecord(
                        rs.getLong("strava_athlete_id"),
                        rs.getString("strava_access_token"),
                        rs.getString("strava_refresh_token"),
                        rs.getObject("strava_token_expires_at", OffsetDateTime.class)
                ))
                .optional();
    }

    private Runner mapRunner(ResultSet rs, int rowNum) throws SQLException {
        return new Runner(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("full_name"),
                rs.getString("normalized_name"),
                Gender.fromDbValue(rs.getString("gender")),
                toNullableInt(rs, "birth_year"),
                rs.getString("city"),
                rs.getString("club"),
                rs.getString("bio"),
                rs.getBoolean("is_hidden"),
                rs.getObject("user_id", UUID.class),
                rs.getObject("claimed_at", OffsetDateTime.class),
                toNullableLong(rs, "strava_athlete_id"),
                rs.getObject("strava_connected_at", OffsetDateTime.class)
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
