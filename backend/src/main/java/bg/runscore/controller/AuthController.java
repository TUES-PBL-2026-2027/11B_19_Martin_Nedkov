package bg.runscore.controller;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.dto.AuthMessageDto;
import bg.runscore.dto.AuthResponseDto;
import bg.runscore.dto.AuthUserDto;
import bg.runscore.dto.ForgotPasswordRequest;
import bg.runscore.dto.LoginRequest;
import bg.runscore.dto.RegisterRequest;
import bg.runscore.dto.ResetPasswordRequest;
import bg.runscore.dto.VerifyEmailRequest;
import bg.runscore.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtTokenService jwtTokenService;

    public AuthController(AuthService authService, JwtTokenService jwtTokenService) {
        this.authService = authService;
        this.jwtTokenService = jwtTokenService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponseDto register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    public AuthResponseDto login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/me")
    public AuthUserDto me(
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return authService.getCurrentUser(actor);
    }

    @PostMapping("/verify-email")
    public AuthMessageDto verifyEmail(
            @Valid @RequestBody VerifyEmailRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = null;
        try {
            actor = jwtTokenService.parseOptionalBearer(authorizationHeader).orElse(null);
        } catch (RuntimeException ignored) {
            // Allow verifying via email + code even if the caller holds a stale token
        }
        return authService.verifyEmail(request, actor);
    }

    @PostMapping("/resend-verification")
    public AuthMessageDto resendVerification(
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return authService.resendVerificationEmail(actor);
    }

    @PostMapping("/forgot-password")
    public AuthMessageDto forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        return authService.requestPasswordReset(request);
    }

    @PostMapping("/reset-password")
    public AuthMessageDto resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return authService.resetPassword(request);
    }
}
