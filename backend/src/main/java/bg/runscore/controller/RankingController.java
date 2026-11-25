package bg.runscore.controller;

import bg.runscore.dto.RankingEntryDto;
import bg.runscore.service.RankingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/rankings")
public class RankingController {

    private final RankingService rankingService;

    public RankingController(RankingService rankingService) {
        this.rankingService = rankingService;
    }

    @GetMapping
    public List<RankingEntryDto> getRankings(
            @RequestParam(required = false) String gender,
            @RequestParam(defaultValue = "all") String discipline,
            @RequestParam(defaultValue = "10k") String equivDistance,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "100") int limit
    ) {
        return rankingService.getRankings(gender, discipline, equivDistance, q, limit);
    }
}
