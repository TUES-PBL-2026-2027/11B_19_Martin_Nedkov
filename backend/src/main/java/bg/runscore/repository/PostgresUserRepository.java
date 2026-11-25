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
                        SELECT id, email, password_hash, display_name, role, created_at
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
                        SELECT id, email, password_hash, display_name, role, created_at
                        FROM users
                        WHERE id = :id
                        """)
                .param("id", id)
                .query(this::mapUser)
                .optional();
    }

    @Override
    public UserAccount createUser(String email, String passwordHash, String displayName, String role) {
        return jdbcClient.sql("""
                        INSERT INTO users (email, password_hash, display_name, role)
                        VALUES (:email, :passwordHash, :displayName, :role)
                        RETURNING id, email, password_hash, display_name, role, created_at
                        """)
                .param("email", email.trim().toLowerCase())
                .param("passwordHash", passwordHash)
                .param("displayName", displayName.trim())
                .param("role", role)
                .query(this::mapUser)
                .single();
    }

    @Override
    public UserAccount updateRole(UUID id, String role) {
        return jdbcClient.sql("""
                        UPDATE users
                        SET role = :role
                        WHERE id = :id
                        RETURNING id, email, password_hash, display_name, role, created_at
                        """)
                .param("id", id)
                .param("role", role)
                .query(this::mapUser)
                .single();
    }

    private UserAccount mapUser(ResultSet rs, int rowNum) throws SQLException {
        return new UserAccount(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("password_hash"),
                rs.getString("display_name"),
                rs.getString("role"),
                rs.getObject("created_at", OffsetDateTime.class)
        );
    }
}
