package bg.runscore.dto;

import jakarta.validation.constraints.Size;

public record ReviewPrivacyRemovalRequest(
        boolean approve,
        @Size(max = 500)
        String reviewerNote
) {
}
