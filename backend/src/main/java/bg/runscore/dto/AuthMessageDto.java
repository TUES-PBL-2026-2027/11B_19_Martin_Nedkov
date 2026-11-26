package bg.runscore.dto;

public record AuthMessageDto(
        String message,
        boolean emailSent
) {
}
