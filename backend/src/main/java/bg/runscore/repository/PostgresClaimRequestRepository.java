package bg.runscore.repository;

import bg.runscore.dto.ClaimRequestDto;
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
public class PostgresClaimRequestRepository implements ClaimRequestRepository {

    private static final String CLAIM_SELECT = """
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
            """;

    private final JdbcClient jdbcClient;

    public PostgresClaimRequestRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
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
        StringBuilder sql = new StringBuilder(CLAIM_SELECT).append(" WHERE 1 = 1");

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
        return jdbcClient.sql(CLAIM_SELECT + " WHERE cr.id = :id")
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
}
