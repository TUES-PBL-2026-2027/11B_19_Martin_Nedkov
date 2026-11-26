package bg.runscore.dto;

import jakarta.validation.constraints.NotBlank;

public record VerifyEmailRequest(
        String email,
        @NotBlank(message = "Verification code is required")
        String code
) {
}
