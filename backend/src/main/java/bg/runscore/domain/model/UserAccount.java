package bg.runscore.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UserAccount(
        UUID id,
        String email,
        String passwordHash,
        String displayName,
        String role,
        boolean emailVerified,
        OffsetDateTime emailVerifiedAt,
        OffsetDateTime createdAt
) {
}
