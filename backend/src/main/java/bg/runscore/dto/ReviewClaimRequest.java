package bg.runscore.dto;

import jakarta.validation.constraints.Size;

public record ReviewClaimRequest(
        boolean approve,
        @Size(max = 400)
        String reviewerNote
) {
}
