package bg.runscore.dto;

import jakarta.validation.constraints.NotBlank;

public record GpxClaimRequest(
        @NotBlank(message = "GPX file content is required")
        String gpxContent,
        String fileName
) {
}
