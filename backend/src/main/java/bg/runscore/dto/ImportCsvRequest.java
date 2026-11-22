package bg.runscore.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ImportCsvRequest(
        @NotNull UUID raceDistanceId,
        @NotBlank String csvContent
) {
}
