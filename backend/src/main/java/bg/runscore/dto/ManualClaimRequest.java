package bg.runscore.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManualClaimRequest(
        @NotBlank(message = "Please provide a short verification note")
        @Size(max = 500, message = "Verification note must be at most 500 characters")
        String note
) {
}
