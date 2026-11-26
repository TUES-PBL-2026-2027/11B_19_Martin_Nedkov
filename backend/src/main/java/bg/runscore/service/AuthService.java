package bg.runscore.service;

import bg.runscore.domain.auth.AuthCodeGenerator;
import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.domain.auth.PasswordHasher;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.UserAccount;
import bg.runscore.dto.AuthMessageDto;
import bg.runscore.dto.AuthResponseDto;
import bg.runscore.dto.AuthUserDto;
import bg.runscore.dto.ForgotPasswordRequest;
import bg.runscore.dto.LoginRequest;
import bg.runscore.dto.RegisterRequest;
import bg.runscore.dto.ResetPasswordRequest;
import bg.runscore.dto.VerifyEmailRequest;
import bg.runscore.repository.RunnerRepository;
import bg.runscore.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private static final String TOKEN_EMAIL_VERIFY = "email_verify";
    private static final String TOKEN_PASSWORD_RESET = "password_reset";
    private static final Duration EMAIL_VERIFY_TTL = Duration.ofMinutes(30);
    private static final Duration PASSWORD_RESET_TTL = Duration.ofMinutes(20);
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);

    private final UserRepository userRepository;
    private final RunnerRepository runnerRepository;
    private final PasswordHasher passwordHasher;
    private final JwtTokenService jwtTokenService;
    private final EmailNotificationService emailNotificationService;
    private final Set<String> adminEmails;

    public AuthService(
            UserRepository userRepository,
            RunnerRepository runnerRepository,
            PasswordHasher passwordHasher,
            JwtTokenService jwtTokenService,
            EmailNotificationService emailNotificationService,
            @Value("${app.auth.admin-emails:}") String adminEmailsConfig
    ) {
        this.userRepository = userRepository;
        this.runnerRepository = runnerRepository;
        this.passwordHasher = passwordHasher;
        this.jwtTokenService = jwtTokenService;
        this.emailNotificationService = emailNotificationService;
        this.adminEmails = Arrays.stream(adminEmailsConfig.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toLowerCase)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Transactional
    public AuthResponseDto register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        String displayName = request.displayName().trim();
        if (displayName.isEmpty()) {
            throw new IllegalArgumentException("Display name must not be blank");
        }
        if (userRepository.findByEmail(email).isPresent()) {
            throw new IllegalArgumentException("An account with this email already exists");
        }

        String hash = passwordHasher.hash(request.password());
        String role = adminEmails.contains(email) ? "admin" : "runner";
        boolean mailReady = emailNotificationService.isConfigured();
        // Auto-verify only when outbound mail is not configured yet (e.g. local dev / unconfigured instance)
        UserAccount created = userRepository.createUser(email, hash, displayName, role, !mailReady);

        if (mailReady) {
            issueAndSendVerificationCode(created);
        }

        AuthenticatedUser principal = new AuthenticatedUser(
                created.id(), created.email(), created.displayName(), created.role()
        );
        String token = jwtTokenService.issueToken(principal);
        return new AuthResponseDto(token, toAuthUserDto(created, Optional.empty()));
    }

    public AuthResponseDto login(LoginRequest request) {
        String email = request.email().trim().toLowerCase();
        UserAccount user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));

        if (!passwordHasher.matches(request.password(), user.passwordHash())) {
            throw new UnauthorizedException("Invalid email or password");
        }

        if (adminEmails.contains(email) && !"admin".equalsIgnoreCase(user.role())) {
            user = userRepository.updateRole(user.id(), "admin");
        }

        Optional<Runner> claimedRunner = runnerRepository.findByUserId(user.id());
        AuthenticatedUser principal = new AuthenticatedUser(
                user.id(), user.email(), user.displayName(), user.role()
        );
        String token = jwtTokenService.issueToken(principal);
        return new AuthResponseDto(token, toAuthUserDto(user, claimedRunner));
    }

    public AuthUserDto getCurrentUser(AuthenticatedUser actor) {
        UserAccount user = userRepository.findById(actor.userId())
                .orElseThrow(() -> new UnauthorizedException("User account no longer exists"));
        Optional<Runner> claimedRunner = runnerRepository.findByUserId(user.id());
        return toAuthUserDto(user, claimedRunner);
    }

    @Transactional
    public AuthMessageDto verifyEmail(VerifyEmailRequest request, AuthenticatedUser optionalActor) {
        String normalizedCode = AuthCodeGenerator.normalizeCode(request.code());
        if (normalizedCode.length() != 6) {
            throw new IllegalArgumentException("Please enter the 6-digit verification code from your email");
        }

        UserAccount user;
        if (optionalActor != null) {
            user = userRepository.findById(optionalActor.userId())
                    .orElseThrow(() -> new UnauthorizedException("User account no longer exists"));
        } else {
            String email = request.email() != null ? request.email().trim().toLowerCase() : "";
            if (email.isBlank()) {
                throw new IllegalArgumentException("Email address is required");
            }
            user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new IllegalArgumentException("Invalid or expired verification code"));
        }

        if (user.emailVerified()) {
            return new AuthMessageDto("Your email address is already verified.", false);
        }

        String codeHash = AuthCodeGenerator.hashCode(TOKEN_EMAIL_VERIFY, normalizedCode);
        boolean consumed = userRepository.consumeValidAuthToken(user.id(), TOKEN_EMAIL_VERIFY, codeHash);
        if (!consumed) {
            throw new IllegalArgumentException("Invalid or expired verification code. Request a new code and try again.");
        }

        userRepository.markEmailVerified(user.id());
        userRepository.invalidateUnusedTokens(user.id(), TOKEN_EMAIL_VERIFY);
        return new AuthMessageDto("Email verified successfully! Your account is now fully active.", false);
    }

    @Transactional
    public AuthMessageDto resendVerificationEmail(AuthenticatedUser actor) {
        UserAccount user = userRepository.findById(actor.userId())
                .orElseThrow(() -> new UnauthorizedException("User account no longer exists"));

        if (user.emailVerified()) {
            return new AuthMessageDto("Your email address is already verified.", false);
        }
        if (!emailNotificationService.isConfigured()) {
            throw new IllegalArgumentException(
                    "Email delivery is not configured on this server yet. Contact the site administrator."
            );
        }

        enforceCooldown(user.id(), TOKEN_EMAIL_VERIFY);
        boolean sent = issueAndSendVerificationCode(user);
        if (!sent) {
            throw new IllegalArgumentException("Could not send verification email right now. Please try again shortly.");
        }
        return new AuthMessageDto("A fresh 6-digit verification code has been sent to " + user.email() + ".", true);
    }

    @Transactional
    public AuthMessageDto requestPasswordReset(ForgotPasswordRequest request) {
        if (!emailNotificationService.isConfigured()) {
            throw new IllegalArgumentException(
                    "Password reset emails are not enabled on this server yet (RESEND_API_KEY or BREVO_API_KEY missing)."
            );
        }

        String email = request.email().trim().toLowerCase();
        Optional<UserAccount> userOpt = userRepository.findByEmail(email);
        if (userOpt.isPresent()) {
            UserAccount user = userOpt.get();
            // Silently respect cooldown without disclosing whether the account exists
            Optional<OffsetDateTime> latest = userRepository.findLatestTokenCreatedAt(user.id(), TOKEN_PASSWORD_RESET);
            boolean withinCooldown = latest.isPresent()
                    && latest.get().plus(RESEND_COOLDOWN).isAfter(OffsetDateTime.now());
            if (!withinCooldown) {
                String code = AuthCodeGenerator.generateSixDigitCode();
                String hash = AuthCodeGenerator.hashCode(TOKEN_PASSWORD_RESET, code);
                userRepository.invalidateUnusedTokens(user.id(), TOKEN_PASSWORD_RESET);
                userRepository.createAuthToken(
                        user.id(),
                        TOKEN_PASSWORD_RESET,
                        hash,
                        OffsetDateTime.now().plus(PASSWORD_RESET_TTL)
                );
                emailNotificationService.sendPasswordResetEmail(user.email(), user.displayName(), code);
            }
        }

        // Always return the same generic message to prevent email enumeration
        return new AuthMessageDto(
                "If an account exists for " + email + ", a 6-digit password reset code has been sent.",
                true
        );
    }

    @Transactional
    public AuthMessageDto resetPassword(ResetPasswordRequest request) {
        String email = request.email().trim().toLowerCase();
        String normalizedCode = AuthCodeGenerator.normalizeCode(request.code());
        if (normalizedCode.length() != 6) {
            throw new IllegalArgumentException("Please enter the 6-digit reset code from your email");
        }

        UserAccount user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired password reset code"));

        String codeHash = AuthCodeGenerator.hashCode(TOKEN_PASSWORD_RESET, normalizedCode);
        boolean consumed = userRepository.consumeValidAuthToken(user.id(), TOKEN_PASSWORD_RESET, codeHash);
        if (!consumed) {
            throw new IllegalArgumentException("Invalid or expired password reset code. Request a new code and try again.");
        }

        String newHash = passwordHasher.hash(request.newPassword());
        userRepository.updatePasswordHash(user.id(), newHash);
        userRepository.invalidateUnusedTokens(user.id(), TOKEN_PASSWORD_RESET);
        if (!user.emailVerified()) {
            // Proving inbox ownership via password reset also proves email ownership
            userRepository.markEmailVerified(user.id());
        }
        return new AuthMessageDto("Password updated! You can now sign in with your new password.", false);
    }

    private boolean issueAndSendVerificationCode(UserAccount user) {
        String code = AuthCodeGenerator.generateSixDigitCode();
        String hash = AuthCodeGenerator.hashCode(TOKEN_EMAIL_VERIFY, code);
        userRepository.invalidateUnusedTokens(user.id(), TOKEN_EMAIL_VERIFY);
        userRepository.createAuthToken(
                user.id(),
                TOKEN_EMAIL_VERIFY,
                hash,
                OffsetDateTime.now().plus(EMAIL_VERIFY_TTL)
        );
        return emailNotificationService.sendVerificationEmail(user.email(), user.displayName(), code);
    }

    private void enforceCooldown(java.util.UUID userId, String tokenType) {
        Optional<OffsetDateTime> latest = userRepository.findLatestTokenCreatedAt(userId, tokenType);
        if (latest.isPresent()) {
            OffsetDateTime allowedAt = latest.get().plus(RESEND_COOLDOWN);
            OffsetDateTime now = OffsetDateTime.now();
            if (allowedAt.isAfter(now)) {
                long secondsLeft = Math.max(1, Duration.between(now, allowedAt).toSeconds());
                throw new IllegalArgumentException(
                        "Please wait " + secondsLeft + " seconds before requesting another email."
                );
            }
        }
    }

    private AuthUserDto toAuthUserDto(UserAccount user, Optional<Runner> claimedRunner) {
        return new AuthUserDto(
                user.id(),
                user.email(),
                user.displayName(),
                user.role(),
                user.emailVerified(),
                emailNotificationService.isConfigured(),
                claimedRunner.map(Runner::getSlug).orElse(null),
                claimedRunner.map(Runner::getFullName).orElse(null)
        );
    }
}
