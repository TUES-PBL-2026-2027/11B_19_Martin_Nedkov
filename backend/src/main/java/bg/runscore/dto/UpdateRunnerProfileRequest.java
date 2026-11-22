package bg.runscore.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record UpdateRunnerProfileRequest(
        @Min(1920) @Max(2025) Integer birthYear,
        String city,
        String club,
        String bio
) {
}
