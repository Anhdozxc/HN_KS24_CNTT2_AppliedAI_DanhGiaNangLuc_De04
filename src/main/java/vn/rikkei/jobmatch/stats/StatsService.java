package vn.rikkei.jobmatch.stats;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.jobmatch.application.ApplicationRepository;
import vn.rikkei.jobmatch.job.JobRepository;

@Service
@Transactional(readOnly = true)
public class StatsService {

    private static final List<String> LEVELS = List.of("INTERN", "FRESHER", "JUNIOR", "MIDDLE");

    private final JobRepository jobRepository;
    private final ApplicationRepository applicationRepository;

    public StatsService(JobRepository jobRepository, ApplicationRepository applicationRepository) {
        this.jobRepository = jobRepository;
        this.applicationRepository = applicationRepository;
    }

    public List<LevelStats> getJobStats() {
        return LEVELS.stream()
                .map(level -> new LevelStats(
                        level,
                        jobRepository.countByLevelAndStatus(level, "OPEN"),
                        applicationRepository.countByJobLevel(level)))
                .toList();
    }
}
