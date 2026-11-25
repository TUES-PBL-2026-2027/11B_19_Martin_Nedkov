package bg.runscore.service;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.domain.auth.PasswordHasher;
import bg.runscore.domain.model.Runner;
import bg.runscore.domain.model.UserAccount;
import bg.runscore.dto.AuthResponseDto;
import bg.runscore.dto.AuthUserDto;
import bg.runscore.dto.LoginRequest;
import bg.runscore.dto.RegisterRequest;
import bg.runscore.repository.RunnerRepository;
import bg.runscore.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RunnerRepository runnerRepository;
    private final PasswordHasher passwordHasher;
    private final JwtTokenService jwtTokenService;
    private final Set<String> adminEmails;

    public AuthService(
            UserRepository userRepository,
            RunnerRepository runnerRepository,
            PasswordHasher passwordHasher,
            JwtTokenService jwtTokenService,
            @Value("${app.auth.admin-emails:}") String adminEmailsConfig
    ) {
        this.userRepository = userRepository;
        this.runnerRepository = runnerRepository;
        this.passwordHasher = passwordHasher;
        this.jwtTokenService = jwtTokenService;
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
        UserAccount created = userRepository.createUser(email, hash, displayName, role);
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

    private AuthUserDto toAuthUserDto(UserAccount user, Optional<Runner> claimedRunner) {
        return new AuthUserDto(
                user.id(),
                user.email(),
                user.displayName(),
                user.role(),
                claimedRunner.map(Runner::getSlug).orElse(null),
                claimedRunner.map(Runner::getFullName).orElse(null)
        );
    }
}
