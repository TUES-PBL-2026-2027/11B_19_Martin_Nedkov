package bg.runscore.dto;

import java.util.UUID;

public record AuthUserDto(
        UUID id,
        String email,
        String displayName,
        String role,
        boolean emailVerified,
        boolean mailConfigured,
        String claimedRunnerSlug,
        String claimedRunnerName
) {
}
