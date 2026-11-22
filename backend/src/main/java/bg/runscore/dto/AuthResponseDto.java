package bg.runscore.dto;

public record AuthResponseDto(
        String token,
        AuthUserDto user
) {
}
