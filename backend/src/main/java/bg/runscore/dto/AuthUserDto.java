package bg.runscore.dto;

import java.util.UUID;

public record AuthUserDto(
        UUID id,
        String email,
        String displayName,
        String role,
        String claimedRunnerSlug,
        String claimedRunnerName
) {
}
