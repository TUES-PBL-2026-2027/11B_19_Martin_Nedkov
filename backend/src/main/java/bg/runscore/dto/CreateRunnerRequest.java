package bg.runscore.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record CreateRunnerRequest(
        @NotBlank String fullName,
        @NotBlank String gender,
        @Min(1920) @Max(2025) Integer birthYear,
        String city,
        String club,
        String bio
) {
}
