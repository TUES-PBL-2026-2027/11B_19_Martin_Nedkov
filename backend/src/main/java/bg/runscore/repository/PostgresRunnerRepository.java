package bg.runscore.repository;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.VerificationSource;
import bg.runscore.dto.ClaimRequestDto;
import bg.runscore.dto.PrivacyRemovalRequestDto;
import bg.runscore.dto.RunnerDirectoryPageDto;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.dto.RunnerPbDto;
import bg.runscore.dto.RunnerSummaryDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PostgresRunnerRepository implements RunnerRepository {

    private static final String RUNNER_COLUMNS = """
            id, slug, full_name, normalized_name, gender, birth_year,
            city, club, bio, is_hidden, user_id, claimed_at, strava_athlete_id, strava_connected_at
            """;

    private static final long TOP_CITIES_CACHE_TTL_MS = 10L * 60_000L;

    private final JdbcClient jdbcClient;
    private volatile List<String> cachedTopCities = List.of();
    private volatile long topCitiesCachedAtMs = 0L;

    public PostgresRunnerRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Runner> searchRunners(String query, String normalizedQuery) {
        if (query == null || query.isBlank()) {
            return jdbcClient.sql("SELECT " + RUNNER_COLUMNS + " FROM runners WHERE is_hidden = FALSE ORDER BY races_count DESC, full_name ASC LIMIT 30")
                    .query(this::mapRunner)
                    .list();
        }

        return jdbcClient.sql("SELECT " + RUNNER_COLUMNS + """
                        FROM runners
                        WHERE is_hidden = FALSE
                          AND (
                              full_name ILIKE :rawPattern
                              OR normalized_name ILIKE :normPattern
                              OR club ILIKE :rawPattern
                              OR city ILIKE :rawPattern
                          )
                        ORDER BY races_count DESC, full_name ASC
                        LIMIT 30
                        """)
                .param("rawPattern", "%" + query.trim() + "%")
                .param("normPattern", "%" + normalizedQuery + "%")
                .query(this::mapRunner)
                .list();
    }

    @Override
    public RunnerDirectoryPageDto findDirectoryPage(
            String query,
            String normalizedQuery,
            String gender,
            String city,
            boolean claimedOnly,
            int page,
            int pageSize
    ) {
        int safePage = Math.max(1, page);
        int safePageSize = Math.min(Math.max(pageSize, 6), 60);
        int offset = (safePage - 1) * safePageSize;

        StringBuilder where = new StringBuilder(" WHERE r.is_hidden = FALSE ");
        Map<String, Object> params = new LinkedHashMap<>();

        if (query != null && !query.isBlank()) {
            where.append("""
                     AND (
                         r.full_name ILIKE :rawPattern
                         OR r.normalized_name ILIKE :normPattern
                         OR r.club ILIKE :rawPattern
                         OR r.city ILIKE :rawPattern
                     )
                    """);
            params.put("rawPattern", "%" + query.trim() + "%");
            params.put("normPattern", "%" + normalizedQuery + "%");
        }
        if (gender != null && !gender.isBlank()) {
            where.append(" AND r.gender = :gender ");
            params.put("gender", gender.trim().toUpperCase());
        }
        if (city != null && !city.isBlank() && !"All".equalsIgnoreCase(city.trim())) {
            where.append(" AND r.city ILIKE :cityPattern ");
            params.put("cityPattern", "%" + city.trim() + "%");
        }
        if (claimedOnly) {
            where.append(" AND r.user_id IS NOT NULL ");
        }

        String countSql = "SELECT COUNT(*) FROM runners r " + where;
        JdbcClient.StatementSpec countSpec = jdbcClient.sql(countSql);
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            countSpec = countSpec.param(entry.getKey(), entry.getValue());
        }
        long totalItems = countSpec.query(Long.class).single();
        int totalPages = Math.max(1, (int) Math.ceil((double) totalItems / safePageSize));

        // Zero LEFT JOIN / GROUP BY: reads trigger-maintained r.races_count + pg_trgm GIN indexes directly
        String itemsSql = """
                SELECT r.id, r.slug, r.full_name, r.gender, r.birth_year, r.city, r.club,
                       r.is_hidden, (r.user_id IS NOT NULL) AS claimed,
                       r.races_count
                FROM runners r
                """ + where + """
                ORDER BY
                    (r.user_id IS NOT NULL) DESC,
                    r.races_count DESC,
                    r.full_name ASC
                LIMIT :limit OFFSET :offset
                """;

        JdbcClient.StatementSpec itemsSpec = jdbcClient.sql(itemsSql);
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            itemsSpec = itemsSpec.param(entry.getKey(), entry.getValue());
        }
        itemsSpec = itemsSpec.param("limit", safePageSize).param("offset", offset);

        List<RunnerSummaryDto> items = itemsSpec
                .query((rs, rowNum) -> new RunnerSummaryDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("full_name"),
                        rs.getString("gender"),
                        null,
                        rs.getString("city"),
                        rs.getString("club"),
                        rs.getBoolean("is_hidden"),
                        rs.getBoolean("claimed"),
                        rs.getInt("races_count")
                ))
                .list();

        return new RunnerDirectoryPageDto(items, safePage, safePageSize, totalItems, totalPages, getTopCitiesCached());
    }

    private List<String> getTopCitiesCached() {
        long now = System.currentTimeMillis();
        if (now - topCitiesCachedAtMs < TOP_CITIES_CACHE_TTL_MS && !cachedTopCities.isEmpty()) {
            return cachedTopCities;
        }
        List<String> fresh = jdbcClient.sql("""
                        SELECT city
                        FROM runners
                        WHERE is_hidden = FALSE AND city IS NOT NULL AND TRIM(city) <> ''
                        GROUP BY city
                        ORDER BY COUNT(*) DESC, city ASC
                        LIMIT 8
                        """)
                .query(String.class)
                .list();
        cachedTopCities = fresh;
        topCitiesCachedAtMs = now;
        return fresh;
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
        return findBestMatch(normalizedName, Gender.OTHER, birthYear);
    }

    /**
     * Disambiguated athlete matching:
     * 1. Exact match on (normalized_name, birth_year) with compatible gender.
     * 2. Match on (normalized_name, gender) when at least one side lacks a birth_year.
     * Never merges two runners with conflicting known birth years or opposite known genders (M vs F).
     */
    @Override
    public Optional<Runner> findBestMatch(String normalizedName, Gender gender, Integer birthYear) {
        List<Runner> candidates = jdbcClient.sql(
                        "SELECT " + RUNNER_COLUMNS + " FROM runners WHERE normalized_name = :normalizedName ORDER BY (user_id IS NOT NULL) DESC, created_at ASC"
                )
                .param("normalizedName", normalizedName)
                .query(this::mapRunner)
                .list();

        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        // 1. Exact birth year + compatible gender
        if (birthYear != null) {
            for (Runner candidate : candidates) {
                if (birthYear.equals(candidate.getBirthYear()) && isGenderCompatible(candidate.getGender(), gender)) {
                    return Optional.of(candidate);
                }
            }
        }

        // 2. Compatible gender where birth year does not conflict
        for (Runner candidate : candidates) {
            boolean genderOk = isGenderCompatible(candidate.getGender(), gender);
            boolean birthYearConflict = birthYear != null
                    && candidate.getBirthYear() != null
                    && !birthYear.equals(candidate.getBirthYear());
            if (genderOk && !birthYearConflict) {
                return Optional.of(candidate);
            }
        }

        return Optional.empty();
    }

    private boolean isGenderCompatible(Gender existing, Gender incoming) {
        if (existing == null || incoming == null) return true;
        if (existing == Gender.OTHER || incoming == Gender.OTHER) return true;
        return existing == incoming;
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
    public boolean reassignResultToRunner(UUID resultId, UUID fromRunnerId, UUID toRunnerId) {
        int updated = jdbcClient.sql("""
                        UPDATE results
                        SET runner_id = :toRunnerId,
                            updated_at = NOW()
                        WHERE id = :resultId
                          AND runner_id = :fromRunnerId
                        """)
                .param("toRunnerId", toRunnerId)
                .param("resultId", resultId)
                .param("fromRunnerId", fromRunnerId)
                .update();
        return updated > 0;
    }

    @Override
    public UUID insertClaimRequest(
            UUID runnerId,
            UUID userId,
            String method,
            String status,
            String proofSummary,
            UUID reviewedBy
    ) {
        return jdbcClient.sql("""
                        INSERT INTO claim_requests (
                            runner_id, user_id, method, status, proof_summary, reviewed_by, reviewed_at
                        )
                        VALUES (
                            :runnerId, :userId, :method, :status, :proofSummary, :reviewedBy,
                            CASE WHEN :status = 'pending' THEN NULL ELSE NOW() END
                        )
                        RETURNING id
                        """)
                .param("runnerId", runnerId)
                .param("userId", userId)
                .param("method", method)
                .param("status", status)
                .param("proofSummary", proofSummary, Types.VARCHAR)
                .param("reviewedBy", reviewedBy, Types.OTHER)
                .query(UUID.class)
                .single();
    }

    @Override
    public boolean hasPendingClaimRequest(UUID runnerId, UUID userId) {
        if (runnerId == null || userId == null) {
            return false;
        }
        Long count = jdbcClient.sql("""
                        SELECT COUNT(*)
                        FROM claim_requests
                        WHERE runner_id = :runnerId
                          AND user_id = :userId
                          AND status = 'pending'
                        """)
                .param("runnerId", runnerId)
                .param("userId", userId)
                .query(Long.class)
                .single();
        return count != null && count > 0;
    }

    @Override
    public List<ClaimRequestDto> findClaimRequests(String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT cr.id,
                       cr.runner_id,
                       r.slug AS runner_slug,
                       r.full_name AS runner_name,
                       cr.user_id,
                       u.email AS requester_email,
                       u.display_name AS requester_display_name,
                       cr.method,
                       cr.status,
                       cr.proof_summary,
                       cr.reviewer_note,
                       cr.created_at,
                       cr.reviewed_at
                FROM claim_requests cr
                JOIN runners r ON r.id = cr.runner_id
                JOIN users u ON u.id = cr.user_id
                WHERE 1 = 1
                """);

        JdbcClient.StatementSpec spec;
        if (status != null && !status.isBlank() && !"all".equalsIgnoreCase(status)) {
            sql.append(" AND cr.status = :status ORDER BY cr.created_at DESC LIMIT 100");
            spec = jdbcClient.sql(sql.toString()).param("status", status.trim().toLowerCase());
        } else {
            sql.append(" ORDER BY CASE cr.status WHEN 'pending' THEN 0 ELSE 1 END, cr.created_at DESC LIMIT 100");
            spec = jdbcClient.sql(sql.toString());
        }

        return spec.query(this::mapClaimRequest).list();
    }

    @Override
    public Optional<ClaimRequestDto> findClaimRequestById(UUID claimId) {
        return jdbcClient.sql("""
                        SELECT cr.id,
                               cr.runner_id,
                               r.slug AS runner_slug,
                               r.full_name AS runner_name,
                               cr.user_id,
                               u.email AS requester_email,
                               u.display_name AS requester_display_name,
                               cr.method,
                               cr.status,
                               cr.proof_summary,
                               cr.reviewer_note,
                               cr.created_at,
                               cr.reviewed_at
                        FROM claim_requests cr
                        JOIN runners r ON r.id = cr.runner_id
                        JOIN users u ON u.id = cr.user_id
                        WHERE cr.id = :id
                        """)
                .param("id", claimId)
                .query(this::mapClaimRequest)
                .optional();
    }

    @Override
    public boolean updateClaimRequestStatus(UUID claimId, String status, String reviewerNote, UUID reviewedBy) {
        int updated = jdbcClient.sql("""
                        UPDATE claim_requests
                        SET status = :status,
                            reviewer_note = :reviewerNote,
                            reviewed_by = :reviewedBy,
                            reviewed_at = NOW()
                        WHERE id = :id
                          AND status = 'pending'
                        """)
                .param("status", status)
                .param("reviewerNote", reviewerNote, Types.VARCHAR)
                .param("reviewedBy", reviewedBy, Types.OTHER)
                .param("id", claimId)
                .update();
        return updated > 0;
    }

    @Override
    public void rejectOtherPendingClaimsForRunner(UUID runnerId, UUID approvedClaimId, UUID reviewedBy) {
        jdbcClient.sql("""
                        UPDATE claim_requests
                        SET status = 'rejected',
                            reviewer_note = 'Profile was claimed by another verified request.',
                            reviewed_by = :reviewedBy,
                            reviewed_at = NOW()
                        WHERE runner_id = :runnerId
                          AND id <> :approvedClaimId
                          AND status = 'pending'
                        """)
                .param("reviewedBy", reviewedBy, Types.OTHER)
                .param("runnerId", runnerId)
                .param("approvedClaimId", approvedClaimId)
                .update();
    }

    @Override
    public boolean hasPendingPrivacyRemovalRequest(UUID runnerId, String requesterEmail) {
        if (runnerId == null || requesterEmail == null || requesterEmail.isBlank()) {
            return false;
        }
        Long count = jdbcClient.sql("""
                        SELECT COUNT(*)
                        FROM privacy_removal_requests
                        WHERE runner_id = :runnerId
                          AND LOWER(requester_email) = LOWER(:requesterEmail)
                          AND status = 'pending'
                        """)
                .param("runnerId", runnerId)
                .param("requesterEmail", requesterEmail.trim())
                .query(Long.class)
                .single();
        return count != null && count > 0;
    }

    @Override
    public UUID insertPrivacyRemovalRequest(UUID runnerId, String requesterName, String requesterEmail, String reason) {
        return jdbcClient.sql("""
                        INSERT INTO privacy_removal_requests (
                            runner_id, requester_name, requester_email, reason
                        )
                        VALUES (
                            :runnerId, :requesterName, :requesterEmail, :reason
                        )
                        RETURNING id
                        """)
                .param("runnerId", runnerId)
                .param("requesterName", requesterName)
                .param("requesterEmail", requesterEmail)
                .param("reason", reason, Types.VARCHAR)
                .query(UUID.class)
                .single();
    }

    @Override
    public List<PrivacyRemovalRequestDto> findPrivacyRemovalRequests(String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT pr.id,
                       pr.runner_id,
                       r.slug AS runner_slug,
                       r.full_name AS runner_name,
                       pr.requester_name,
                       pr.requester_email,
                       pr.reason,
                       pr.status,
                       pr.reviewer_note,
                       pr.created_at,
                       pr.reviewed_at
                FROM privacy_removal_requests pr
                JOIN runners r ON r.id = pr.runner_id
                WHERE 1 = 1
                """);

        JdbcClient.StatementSpec spec;
        if (status != null && !status.isBlank() && !"all".equalsIgnoreCase(status)) {
            sql.append(" AND pr.status = :status ORDER BY pr.created_at DESC LIMIT 100");
            spec = jdbcClient.sql(sql.toString()).param("status", status.trim().toLowerCase());
        } else {
            sql.append(" ORDER BY CASE pr.status WHEN 'pending' THEN 0 ELSE 1 END, pr.created_at DESC LIMIT 100");
            spec = jdbcClient.sql(sql.toString());
        }

        return spec.query(this::mapPrivacyRemovalRequest).list();
    }

    @Override
    public Optional<PrivacyRemovalRequestDto> findPrivacyRemovalRequestById(UUID requestId) {
        return jdbcClient.sql("""
                        SELECT pr.id,
                               pr.runner_id,
                               r.slug AS runner_slug,
                               r.full_name AS runner_name,
                               pr.requester_name,
                               pr.requester_email,
                               pr.reason,
                               pr.status,
                               pr.reviewer_note,
                               pr.created_at,
                               pr.reviewed_at
                        FROM privacy_removal_requests pr
                        JOIN runners r ON r.id = pr.runner_id
                        WHERE pr.id = :id
                        """)
                .param("id", requestId)
                .query(this::mapPrivacyRemovalRequest)
                .optional();
    }

    @Override
    public boolean updatePrivacyRemovalRequestStatus(UUID requestId, String status, String reviewerNote, UUID reviewedBy) {
        int updated = jdbcClient.sql("""
                        UPDATE privacy_removal_requests
                        SET status = :status,
                            reviewer_note = :reviewerNote,
                            reviewed_by = :reviewedBy,
                            reviewed_at = NOW()
                        WHERE id = :id
                          AND status = 'pending'
                        """)
                .param("status", status)
                .param("reviewerNote", reviewerNote, Types.VARCHAR)
                .param("reviewedBy", reviewedBy, Types.OTHER)
                .param("id", requestId)
                .update();
        return updated > 0;
    }

    @Override
    public void approveOtherPendingPrivacyRequestsForRunner(UUID runnerId, UUID excludedRequestId, UUID reviewedBy) {
        jdbcClient.sql("""
                        UPDATE privacy_removal_requests
                        SET status = 'approved',
                            reviewer_note = 'Profile hidden via another verified GDPR removal request.',
                            reviewed_by = :reviewedBy,
                            reviewed_at = NOW()
                        WHERE runner_id = :runnerId
                          AND id <> :excludedRequestId
                          AND status = 'pending'
                        """)
                .param("reviewedBy", reviewedBy, Types.OTHER)
                .param("runnerId", runnerId)
                .param("excludedRequestId", excludedRequestId)
                .update();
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
    public void updateNationalityIfMissing(UUID runnerId, String nationality) {
        if (nationality == null || nationality.isBlank()) {
            return;
        }
        jdbcClient.sql("""
                        UPDATE runners
                        SET nationality = :nationality,
                            updated_at = NOW()
                        WHERE id = :id
                          AND (nationality IS NULL OR nationality = '')
                        """)
                .param("nationality", nationality)
                .param("id", runnerId)
                .update();
    }

    @Override
    public void overrideNationality(UUID runnerId, String nationality) {
        if (nationality == null || nationality.isBlank()) {
            return;
        }
        jdbcClient.sql("""
                        UPDATE runners
                        SET nationality = :nationality,
                            updated_at = NOW()
                        WHERE id = :id
                          AND (nationality IS DISTINCT FROM :nationality)
                        """)
                .param("nationality", nationality)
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

    @Override
    public List<RunnerHistoryDto> findRaceHistory(UUID runnerId) {
        // Pre-filter to ONLY the race_distance_ids this runner participated in (via idx_results_runner_id)
        // before computing window ranks — avoids scanning all 30,000+ rows in v_race_leaderboard!
        return jdbcClient.sql("""
                        WITH my_results AS (
                            SELECT res.id AS result_id,
                                   res.race_distance_id,
                                   res.bib_number,
                                   res.status,
                                   res.finish_time_ms,
                                   res.distance_achieved_km,
                                   res.laps_completed,
                                   res.category,
                                   ra.slug AS race_slug,
                                   ra.name AS race_name,
                                   ra.start_date,
                                   rd.label AS distance_label,
                                   rd.distance_km,
                                   rd.ranking_mode,
                                   run.gender
                            FROM results res
                            JOIN race_distances rd ON rd.id = res.race_distance_id
                            JOIN races ra ON ra.id = rd.race_id
                            JOIN runners run ON run.id = res.runner_id
                            WHERE res.runner_id = :runnerId
                        )
                        SELECT mr.result_id,
                               mr.race_slug,
                               mr.race_name,
                               mr.start_date,
                               mr.distance_label,
                               mr.distance_km,
                               mr.bib_number,
                               mr.status,
                               format_duration_ms(mr.finish_time_ms) AS finish_time_formatted,
                               CASE
                                   WHEN mr.ranking_mode = 'distance' THEN
                                       format_pace_per_km(mr.finish_time_ms, mr.distance_achieved_km)
                                   ELSE
                                       format_pace_per_km(mr.finish_time_ms, mr.distance_km)
                               END AS pace_per_km,
                               CASE
                                   WHEN mr.ranking_mode = 'distance' AND mr.distance_achieved_km IS NOT NULL AND mr.distance_achieved_km > 0 THEN
                                       1 + (
                                           SELECT COUNT(*)::INTEGER
                                           FROM results r2
                                           WHERE r2.race_distance_id = mr.race_distance_id
                                             AND r2.distance_achieved_km IS NOT NULL
                                             AND r2.distance_achieved_km > 0
                                             AND (
                                                 r2.distance_achieved_km > mr.distance_achieved_km
                                                 OR (r2.distance_achieved_km = mr.distance_achieved_km
                                                     AND COALESCE(r2.laps_completed, 0) > COALESCE(mr.laps_completed, 0))
                                                 OR (r2.distance_achieved_km = mr.distance_achieved_km
                                                     AND COALESCE(r2.laps_completed, 0) = COALESCE(mr.laps_completed, 0)
                                                     AND (CASE WHEN r2.status = 'finished' THEN 0 ELSE 1 END) < (CASE WHEN mr.status = 'finished' THEN 0 ELSE 1 END))
                                                 OR (r2.distance_achieved_km = mr.distance_achieved_km
                                                     AND COALESCE(r2.laps_completed, 0) = COALESCE(mr.laps_completed, 0)
                                                     AND (CASE WHEN r2.status = 'finished' THEN 0 ELSE 1 END) = (CASE WHEN mr.status = 'finished' THEN 0 ELSE 1 END)
                                                     AND r2.finish_time_ms IS NOT NULL
                                                     AND mr.finish_time_ms IS NOT NULL
                                                     AND r2.finish_time_ms < mr.finish_time_ms)
                                             )
                                       )
                                   WHEN mr.ranking_mode = 'time' AND mr.status = 'finished' AND mr.finish_time_ms IS NOT NULL THEN
                                       1 + (
                                           SELECT COUNT(*)::INTEGER
                                           FROM results r2
                                           WHERE r2.race_distance_id = mr.race_distance_id
                                             AND r2.status = 'finished'
                                             AND r2.finish_time_ms IS NOT NULL
                                             AND r2.finish_time_ms < mr.finish_time_ms
                                       )
                               END AS overall_rank,
                               CASE
                                   WHEN mr.ranking_mode = 'distance' AND mr.distance_achieved_km IS NOT NULL AND mr.distance_achieved_km > 0 THEN
                                       1 + (
                                           SELECT COUNT(*)::INTEGER
                                           FROM results r2
                                           JOIN runners run2 ON run2.id = r2.runner_id
                                           WHERE r2.race_distance_id = mr.race_distance_id
                                             AND run2.gender = mr.gender
                                             AND r2.distance_achieved_km IS NOT NULL
                                             AND r2.distance_achieved_km > 0
                                             AND (
                                                 r2.distance_achieved_km > mr.distance_achieved_km
                                                 OR (r2.distance_achieved_km = mr.distance_achieved_km
                                                     AND COALESCE(r2.laps_completed, 0) > COALESCE(mr.laps_completed, 0))
                                                 OR (r2.distance_achieved_km = mr.distance_achieved_km
                                                     AND COALESCE(r2.laps_completed, 0) = COALESCE(mr.laps_completed, 0)
                                                     AND (CASE WHEN r2.status = 'finished' THEN 0 ELSE 1 END) < (CASE WHEN mr.status = 'finished' THEN 0 ELSE 1 END))
                                                 OR (r2.distance_achieved_km = mr.distance_achieved_km
                                                     AND COALESCE(r2.laps_completed, 0) = COALESCE(mr.laps_completed, 0)
                                                     AND (CASE WHEN r2.status = 'finished' THEN 0 ELSE 1 END) = (CASE WHEN mr.status = 'finished' THEN 0 ELSE 1 END)
                                                     AND r2.finish_time_ms IS NOT NULL
                                                     AND mr.finish_time_ms IS NOT NULL
                                                     AND r2.finish_time_ms < mr.finish_time_ms)
                                             )
                                       )
                                   WHEN mr.ranking_mode = 'time' AND mr.status = 'finished' AND mr.finish_time_ms IS NOT NULL THEN
                                       1 + (
                                           SELECT COUNT(*)::INTEGER
                                           FROM results r2
                                           JOIN runners run2 ON run2.id = r2.runner_id
                                           WHERE r2.race_distance_id = mr.race_distance_id
                                             AND r2.status = 'finished'
                                             AND r2.finish_time_ms IS NOT NULL
                                             AND r2.finish_time_ms < mr.finish_time_ms
                                             AND run2.gender = mr.gender
                                       )
                               END AS gender_rank,
                               mr.category,
                               mr.ranking_mode,
                               mr.distance_achieved_km,
                               mr.laps_completed
                        FROM my_results mr
                        ORDER BY mr.start_date DESC
                        """)
                .param("runnerId", runnerId)
                .query((rs, rowNum) -> new RunnerHistoryDto(
                        rs.getObject("result_id", UUID.class),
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
                        rs.getString("category"),
                        rs.getString("ranking_mode"),
                        rs.getBigDecimal("distance_achieved_km"),
                        toNullableInt(rs, "laps_completed")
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

    private ClaimRequestDto mapClaimRequest(ResultSet rs, int rowNum) throws SQLException {
        return new ClaimRequestDto(
                rs.getObject("id", UUID.class),
                rs.getObject("runner_id", UUID.class),
                rs.getString("runner_slug"),
                rs.getString("runner_name"),
                rs.getObject("user_id", UUID.class),
                rs.getString("requester_email"),
                rs.getString("requester_display_name"),
                rs.getString("method"),
                rs.getString("status"),
                rs.getString("proof_summary"),
                rs.getString("reviewer_note"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("reviewed_at", OffsetDateTime.class)
        );
    }

    private PrivacyRemovalRequestDto mapPrivacyRemovalRequest(ResultSet rs, int rowNum) throws SQLException {
        return new PrivacyRemovalRequestDto(
                rs.getObject("id", UUID.class),
                rs.getObject("runner_id", UUID.class),
                rs.getString("runner_slug"),
                rs.getString("runner_name"),
                rs.getString("requester_name"),
                rs.getString("requester_email"),
                rs.getString("reason"),
                rs.getString("status"),
                rs.getString("reviewer_note"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("reviewed_at", OffsetDateTime.class)
        );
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
