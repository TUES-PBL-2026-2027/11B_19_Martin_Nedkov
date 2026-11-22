package bg.runscore.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateSyncSourceRequest(
        @NotNull UUID raceDistanceId,
        @NotBlank String providerKey,
        String sourceUrl,
        boolean enabled,
        @Min(5) int pollIntervalSeconds
) {
}
