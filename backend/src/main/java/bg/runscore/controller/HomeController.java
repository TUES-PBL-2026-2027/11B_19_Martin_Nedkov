package bg.runscore.controller;

import bg.runscore.dto.HomeOverviewDto;
import bg.runscore.service.HomeOverviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/home")
public class HomeController {

    private final HomeOverviewService homeOverviewService;

    public HomeController(HomeOverviewService homeOverviewService) {
        this.homeOverviewService = homeOverviewService;
    }

    @GetMapping
    public HomeOverviewDto getHomeOverview() {
        return homeOverviewService.getOverview();
    }
}
