package bg.runscore.controller;

import bg.runscore.domain.auth.AuthenticatedUser;
import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.dto.StravaStatusDto;
import bg.runscore.dto.StravaSyncResponse;
import bg.runscore.service.StravaService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;

@RestController
@RequestMapping("/api/strava")
public class StravaController {

    private final StravaService stravaService;
    private final JwtTokenService jwtTokenService;

    public StravaController(StravaService stravaService, JwtTokenService jwtTokenService) {
        this.stravaService = stravaService;
        this.jwtTokenService = jwtTokenService;
    }

    @GetMapping("/status")
    public StravaStatusDto getStatus() {
        return stravaService.getStatus();
    }

    @GetMapping("/connect/{runnerSlug}")
    public Map<String, String> getConnectUrl(
            @PathVariable String runnerSlug,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return Map.of("authorizeUrl", stravaService.buildAuthorizeUrl(runnerSlug, actor));
    }

    @GetMapping("/claim-connect/{runnerSlug}")
    public Map<String, String> getClaimConnectUrl(
            @PathVariable String runnerSlug,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return Map.of("authorizeUrl", stravaService.buildClaimAuthorizeUrl(runnerSlug, actor));
    }

    @GetMapping("/callback")
    public ResponseEntity<Void> handleCallback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error
    ) {
        String redirectTarget = stravaService.handleOAuthCallback(code, state, error);
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, URI.create(redirectTarget).toString())
                .build();
    }

    @PostMapping("/sync/{runnerSlug}")
    public StravaSyncResponse syncStrava(
            @PathVariable String runnerSlug,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        AuthenticatedUser actor = jwtTokenService.requireBearer(authorizationHeader);
        return stravaService.syncVerifiedPrs(runnerSlug, actor);
    }
}
