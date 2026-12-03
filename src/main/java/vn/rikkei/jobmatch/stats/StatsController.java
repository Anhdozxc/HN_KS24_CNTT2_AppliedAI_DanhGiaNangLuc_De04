package vn.rikkei.jobmatch.stats;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatsController {

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/api/jobs/stats")
    public List<LevelStats> getStats() {
        return statsService.getJobStats();
    }
}
