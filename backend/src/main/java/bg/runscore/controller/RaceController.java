package bg.runscore.controller;

import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.dto.CreateRaceRequest;
import bg.runscore.dto.LeaderboardEntryDto;
import bg.runscore.dto.LiveStandingDto;
import bg.runscore.dto.RaceDetailDto;
import bg.runscore.dto.RaceSummaryDto;
import bg.runscore.service.RaceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/races")
public class RaceController {

    private final RaceService raceService;
    private final JwtTokenService jwtTokenService;

    public RaceController(RaceService raceService, JwtTokenService jwtTokenService) {
        this.raceService = raceService;
        this.jwtTokenService = jwtTokenService;
    }

    @GetMapping
    public List<RaceSummaryDto> listRaces(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String surface,
            @RequestParam(required = false) String q
    ) {
        return raceService.listRaces(status, surface, q);
    }

    @GetMapping("/{slug}")
    public RaceDetailDto getRaceDetail(@PathVariable String slug) {
        return raceService.getRaceDetail(slug);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RaceDetailDto createRace(
            @Valid @RequestBody CreateRaceRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorizationHeader
    ) {
        jwtTokenService.requireOrganizerOrAdmin(authorizationHeader);
        return raceService.createRace(request);
    }

    @GetMapping("/{slug}/leaderboard")
    public List<LeaderboardEntryDto> getLeaderboard(
            @PathVariable String slug,
            @RequestParam(required = false) UUID distanceId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String q
    ) {
        return raceService.getLeaderboard(slug, distanceId, gender, q);
    }

    @GetMapping("/{slug}/live")
    public List<LiveStandingDto> getLiveStandings(
            @PathVariable String slug,
            @RequestParam(required = false) UUID distanceId
    ) {
        return raceService.getLiveStandings(slug, distanceId);
    }
}
