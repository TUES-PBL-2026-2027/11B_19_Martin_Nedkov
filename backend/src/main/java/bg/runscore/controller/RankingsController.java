package bg.runscore.controller;

import bg.runscore.dto.RankingsResponseDto;
import bg.runscore.service.RankingsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rankings")
public class RankingsController {

    private final RankingsService rankingsService;

    public RankingsController(RankingsService rankingsService) {
        this.rankingsService = rankingsService;
    }

    @GetMapping
    public RankingsResponseDto getRankings(
            @RequestParam(defaultValue = "5k") String category,
            @RequestParam(defaultValue = "M") String gender,
            @RequestParam(required = false) Integer year,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return rankingsService.getRankings(category, gender, year, limit);
    }
}
