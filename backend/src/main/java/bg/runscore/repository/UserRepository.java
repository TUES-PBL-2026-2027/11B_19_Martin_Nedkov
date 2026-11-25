package bg.runscore.repository;

import bg.runscore.domain.model.UserAccount;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository {

    Optional<UserAccount> findByEmail(String email);

    Optional<UserAccount> findById(UUID id);

    UserAccount createUser(String email, String passwordHash, String displayName, String role);

    UserAccount updateRole(UUID id, String role);
}
