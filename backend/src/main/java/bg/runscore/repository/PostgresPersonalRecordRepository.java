package bg.runscore.repository;

import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.dto.RunnerPbDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Repository
public class PostgresPersonalRecordRepository implements PersonalRecordRepository {

    private final JdbcClient jdbcClient;

    public PostgresPersonalRecordRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<RunnerPbDto> findOfficialRacePersonalBests(UUID runnerId) {
        return jdbcClient.sql("""
                        SELECT DISTINCT ON (rd.distance_km)
                               rd.distance_km,
                               rd.label AS distance_label,
                               res.finish_time_ms AS pb_time_ms,
                               format_duration_ms(res.finish_time_ms) AS pb_formatted,
                               format_pace_per_km(res.finish_time_ms, rd.distance_km) AS pb_pace_per_km,
                               ra.name AS race_name,
                               ra.start_date AS achieved_on
                        FROM results res
                        JOIN race_distances rd ON rd.id = res.race_distance_id
                        JOIN races ra ON ra.id = rd.race_id
                        WHERE res.runner_id = :runnerId
                          AND rd.ranking_mode = 'time'
                          AND res.status = 'finished'
                          AND res.finish_time_ms IS NOT NULL
                        ORDER BY rd.distance_km ASC, res.finish_time_ms ASC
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
}
