package bg.runscore.repository;

import bg.runscore.domain.model.UserAccount;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PostgresUserRepository implements UserRepository {

    private final JdbcClient jdbcClient;

    public PostgresUserRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<UserAccount> findByEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }
        return jdbcClient.sql("""
                        SELECT id, email, password_hash, display_name, role,
                               email_verified, email_verified_at, created_at
                        FROM users
                        WHERE LOWER(email) = LOWER(:email)
                        LIMIT 1
                        """)
                .param("email", email.trim())
                .query(this::mapUser)
                .optional();
    }

    @Override
    public Optional<UserAccount> findById(UUID id) {
        return jdbcClient.sql("""
                        SELECT id, email, password_hash, display_name, role,
                               email_verified, email_verified_at, created_at
                        FROM users
                        WHERE id = :id
                        """)
                .param("id", id)
                .query(this::mapUser)
                .optional();
    }

    @Override
    public UserAccount createUser(
            String email,
            String passwordHash,
            String displayName,
            String role,
            boolean emailVerified
    ) {
        return jdbcClient.sql("""
                        INSERT INTO users (email, password_hash, display_name, role, email_verified, email_verified_at)
                        VALUES (:email, :passwordHash, :displayName, :role, :emailVerified,
                                CASE WHEN :emailVerified THEN NOW() ELSE NULL END)
                        RETURNING id, email, password_hash, display_name, role,
                                  email_verified, email_verified_at, created_at
                        """)
                .param("email", email.trim().toLowerCase())
                .param("passwordHash", passwordHash)
                .param("displayName", displayName.trim())
                .param("role", role)
                .param("emailVerified", emailVerified)
                .query(this::mapUser)
                .single();
    }

    @Override
    public UserAccount updateRole(UUID id, String role) {
        return jdbcClient.sql("""
                        UPDATE users
                        SET role = :role
                        WHERE id = :id
                        RETURNING id, email, password_hash, display_name, role,
                                  email_verified, email_verified_at, created_at
                        """)
                .param("id", id)
                .param("role", role)
                .query(this::mapUser)
                .single();
    }

    @Override
    public UserAccount markEmailVerified(UUID id) {
        return jdbcClient.sql("""
                        UPDATE users
                        SET email_verified = TRUE,
                            email_verified_at = COALESCE(email_verified_at, NOW())
                        WHERE id = :id
                        RETURNING id, email, password_hash, display_name, role,
                                  email_verified, email_verified_at, created_at
                        """)
                .param("id", id)
                .query(this::mapUser)
                .single();
    }

    @Override
    public void updatePasswordHash(UUID id, String passwordHash) {
        jdbcClient.sql("""
                        UPDATE users
                        SET password_hash = :passwordHash
                        WHERE id = :id
                        """)
                .param("id", id)
                .param("passwordHash", passwordHash)
                .update();
    }

    @Override
    public void invalidateUnusedTokens(UUID userId, String tokenType) {
        jdbcClient.sql("""
                        UPDATE auth_tokens
                        SET used_at = NOW()
                        WHERE user_id = :userId
                          AND token_type = :tokenType
                          AND used_at IS NULL
                        """)
                .param("userId", userId)
                .param("tokenType", tokenType)
                .update();
    }

    @Override
    public void createAuthToken(UUID userId, String tokenType, String codeHash, OffsetDateTime expiresAt) {
        jdbcClient.sql("""
                        INSERT INTO auth_tokens (user_id, token_type, code_hash, expires_at)
                        VALUES (:userId, :tokenType, :codeHash, :expiresAt)
                        """)
                .param("userId", userId)
                .param("tokenType", tokenType)
                .param("codeHash", codeHash)
                .param("expiresAt", expiresAt)
                .update();
    }

    @Override
    public Optional<OffsetDateTime> findLatestTokenCreatedAt(UUID userId, String tokenType) {
        return jdbcClient.sql("""
                        SELECT created_at
                        FROM auth_tokens
                        WHERE user_id = :userId
                          AND token_type = :tokenType
                        ORDER BY created_at DESC
                        LIMIT 1
                        """)
                .param("userId", userId)
                .param("tokenType", tokenType)
                .query(OffsetDateTime.class)
                .optional();
    }

    @Override
    public boolean consumeValidAuthToken(UUID userId, String tokenType, String codeHash) {
        int updated = jdbcClient.sql("""
                        UPDATE auth_tokens
                        SET used_at = NOW()
                        WHERE id = (
                            SELECT id
                            FROM auth_tokens
                            WHERE user_id = :userId
                              AND token_type = :tokenType
                              AND code_hash = :codeHash
                              AND used_at IS NULL
                              AND expires_at > NOW()
                            ORDER BY created_at DESC
                            LIMIT 1
                        )
                        """)
                .param("userId", userId)
                .param("tokenType", tokenType)
                .param("codeHash", codeHash)
                .update();
        return updated > 0;
    }

    private UserAccount mapUser(ResultSet rs, int rowNum) throws SQLException {
        return new UserAccount(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("password_hash"),
                rs.getString("display_name"),
                rs.getString("role"),
                rs.getBoolean("email_verified"),
                rs.getObject("email_verified_at", OffsetDateTime.class),
                rs.getObject("created_at", OffsetDateTime.class)
        );
    }
}
