package bg.runscore.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PrivacyRemovalRequestPayload(
        @NotBlank(message = "Your full name is required")
        @Size(max = 120)
        String requesterName,

        @NotBlank(message = "Email address is required")
        @Email(message = "Please enter a valid email address")
        @Size(max = 180)
        String requesterEmail,

        @Size(max = 1000)
        String reason
) {
}
