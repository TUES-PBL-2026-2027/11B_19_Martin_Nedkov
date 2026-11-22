package bg.runscore.repository;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.Runner;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;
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
public class PostgresRunnerRepository implements RunnerRepository {

    private final JdbcClient jdbcClient;

    public PostgresRunnerRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Runner> searchRunners(String query, String normalizedQuery) {
        if (query == null || query.isBlank()) {
            return jdbcClient.sql("""
                            SELECT id, slug, full_name, normalized_name, gender, birth_year,
                                   city, club, is_hidden, claimed_at
                            FROM runners
                            ORDER BY full_name ASC
                            LIMIT 50
                            """)
                    .query(this::mapRunner)
                    .list();
        }

        return jdbcClient.sql("""
                        SELECT id, slug, full_name, normalized_name, gender, birth_year,
                               city, club, is_hidden, claimed_at
                        FROM runners
                        WHERE is_hidden = FALSE
                          AND (
                              full_name ILIKE :rawPattern
                              OR normalized_name ILIKE :normPattern
                              OR COALESCE(club, '') ILIKE :rawPattern
                              OR COALESCE(city, '') ILIKE :rawPattern
                          )
                        ORDER BY full_name ASC
                        LIMIT 50
                        """)
                .param("rawPattern", "%" + query.trim() + "%")
                .param("normPattern", "%" + normalizedQuery + "%")
                .query(this::mapRunner)
                .list();
    }

    @Override
    public Optional<Runner> findBySlug(String slug) {
        return jdbcClient.sql("""
                        SELECT id, slug, full_name, normalized_name, gender, birth_year,
                               city, club, is_hidden, claimed_at
                        FROM runners
                        WHERE slug = :slug
                        """)
                .param("slug", slug)
                .query(this::mapRunner)
                .optional();
    }

    @Override
    public Optional<Runner> findByNormalizedNameAndBirthYear(String normalizedName, Integer birthYear) {
        if (birthYear != null) {
            Optional<Runner> exact = jdbcClient.sql("""
                            SELECT id, slug, full_name, normalized_name, gender, birth_year,
                                   city, club, is_hidden, claimed_at
                            FROM runners
                            WHERE normalized_name = :normalizedName AND birth_year = :birthYear
                            LIMIT 1
                            """)
                    .param("normalizedName", normalizedName)
                    .param("birthYear", birthYear)
                    .query(this::mapRunner)
                    .optional();
            if (exact.isPresent()) {
                return exact;
            }
        }
        return jdbcClient.sql("""
                        SELECT id, slug, full_name, normalized_name, gender, birth_year,
                               city, club, is_hidden, claimed_at
                        FROM runners
                        WHERE normalized_name = :normalizedName
                        LIMIT 1
                        """)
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
            String club
    ) {
        UUID id = jdbcClient.sql("""
                        INSERT INTO runners (slug, full_name, normalized_name, gender, birth_year, club)
                        VALUES (:slug, :fullName, :normalizedName, :gender, :birthYear, :club)
                        RETURNING id
                        """)
                .param("slug", slug)
                .param("fullName", fullName)
                .param("normalizedName", normalizedName)
                .param("gender", gender.getDbValue())
                .param("birthYear", birthYear, Types.INTEGER)
                .param("club", club, Types.VARCHAR)
                .query(UUID.class)
                .single();

        return new Runner(id, slug, fullName, normalizedName, gender, birthYear, null, club, false, null);
    }

    @Override
    public void updatePrivacy(UUID runnerId, boolean hidden) {
        jdbcClient.sql("""
                        UPDATE runners
                        SET is_hidden = :hidden, updated_at = NOW()
                        WHERE id = :id
                        """)
                .param("hidden", hidden)
                .param("id", runnerId)
                .update();
    }

    @Override
    public List<RunnerPbDto> findPersonalBests(UUID runnerId) {
        return jdbcClient.sql("""
                        SELECT distance_km, distance_label, pb_time_ms, pb_formatted,
                               pb_pace_per_km, race_name, achieved_on
                        FROM v_runner_pbs
                        WHERE runner_id = :runnerId
                        ORDER BY distance_km ASC
                        """)
                .param("runnerId", runnerId)
                .query((rs, rowNum) -> new RunnerPbDto(
                        rs.getBigDecimal("distance_km"),
                        rs.getString("distance_label"),
                        rs.getLong("pb_time_ms"),
                        rs.getString("pb_formatted"),
                        rs.getString("pb_pace_per_km"),
                        rs.getString("race_name"),
                        rs.getObject("achieved_on", OffsetDateTime.class)
                ))
                .list();
    }

    @Override
    public List<RunnerHistoryDto> findRaceHistory(UUID runnerId) {
        return jdbcClient.sql("""
                        SELECT race_slug, race_name, start_date, distance_label, distance_km,
                               bib_number, status, finish_time_formatted, pace_per_km,
                               overall_rank, gender_rank, category
                        FROM v_race_leaderboard
                        WHERE runner_id = :runnerId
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
                rs.getBoolean("is_hidden"),
                rs.getObject("claimed_at", OffsetDateTime.class)
        );
    }

    private Integer toNullableInt(ResultSet rs, String col) throws SQLException {
        Object value = rs.getObject(col);
        return value != null ? ((Number) value).intValue() : null;
    }
}
