package bg.runscore.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Please enter a valid email address")
        String email,
        @NotBlank(message = "Reset code is required")
        String code,
        @NotBlank(message = "New password is required")
        @Size(min = 6, max = 128, message = "Password must be at least 6 characters")
        String newPassword
) {
}
