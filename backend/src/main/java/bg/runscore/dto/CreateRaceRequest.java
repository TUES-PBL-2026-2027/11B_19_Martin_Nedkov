package bg.runscore.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record CreateRaceRequest(
        @NotBlank String name,
        @NotBlank String city,
        String region,
        @NotNull OffsetDateTime startDate,
        @NotBlank String surface,
        String status,
        String organizerName,
        String websiteUrl,
        String registrationUrl,
        @NotEmpty @Valid List<DistanceInput> distances
) {
    public record DistanceInput(
            @NotBlank String label,
            @NotNull @DecimalMin("0.1") BigDecimal distanceKm,
            @Min(0) int elevationGainM
    ) {
    }
}
