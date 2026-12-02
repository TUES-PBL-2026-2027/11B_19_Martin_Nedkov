package bg.runscore.repository;

import bg.runscore.dto.PrivacyRemovalRequestDto;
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
public class PostgresPrivacyRequestRepository implements PrivacyRequestRepository {

    private static final String PRIVACY_REQUEST_SELECT = """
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
            """;

    private final JdbcClient jdbcClient;

    public PostgresPrivacyRequestRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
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
        StringBuilder sql = new StringBuilder(PRIVACY_REQUEST_SELECT).append(" WHERE 1 = 1");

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
        return jdbcClient.sql(PRIVACY_REQUEST_SELECT + " WHERE pr.id = :id")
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
}
