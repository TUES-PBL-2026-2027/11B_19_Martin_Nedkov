package bg.runscore.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreatePersonalRecordRequest(
        @NotBlank String distanceLabel,
        @NotNull @DecimalMin("0.1") BigDecimal distanceKm,
        @NotBlank String time,
        @NotNull LocalDate achievedDate,
        String eventName,
        String proofUrl
) {
}
