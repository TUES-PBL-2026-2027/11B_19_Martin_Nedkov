package bg.runscore.repository;

import bg.runscore.domain.model.UserAccount;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository {

    Optional<UserAccount> findByEmail(String email);

    Optional<UserAccount> findById(UUID id);

    UserAccount createUser(String email, String passwordHash, String displayName, String role, boolean emailVerified);

    UserAccount updateRole(UUID id, String role);

    UserAccount markEmailVerified(UUID id);

    void updatePasswordHash(UUID id, String passwordHash);

    void invalidateUnusedTokens(UUID userId, String tokenType);

    void createAuthToken(UUID userId, String tokenType, String codeHash, OffsetDateTime expiresAt);

    Optional<OffsetDateTime> findLatestTokenCreatedAt(UUID userId, String tokenType);

    boolean consumeValidAuthToken(UUID userId, String tokenType, String codeHash);
}
