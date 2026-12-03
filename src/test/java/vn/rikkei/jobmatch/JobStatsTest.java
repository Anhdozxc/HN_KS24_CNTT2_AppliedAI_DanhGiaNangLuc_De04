package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.jobmatch.application.ApplicationRepository;
import vn.rikkei.jobmatch.application.JobApplication;
import vn.rikkei.jobmatch.job.Job;
import vn.rikkei.jobmatch.job.JobRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class JobStatsTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void stats_duongDanThangPathVariableVaTraDungDuLieuMau() throws Exception {
        // /api/jobs/stats phải trả 200, không bị hiểu nhầm thành /api/jobs/{id} (400)
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[*].level", contains("INTERN", "FRESHER", "JUNIOR", "MIDDLE")))
                .andExpect(jsonPath("$[*].openJobs", contains(1, 2, 1, 0)))
                .andExpect(jsonPath("$[*].applications", contains(1, 2, 0, 0)));

        // Path id không phải số vẫn trả 400
        mvc.perform(get("/api/jobs/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void stats_capNhatDungSauKhiNopHoSoVaHired() throws Exception {
        // Nộp thêm hồ sơ vào tin JUNIOR (id=3) -> JUNIOR applications tăng từ 0 lên 1
        mvc.perform(post("/api/jobs/3/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"junior.dev@example.com\"}"))
                .andExpect(status().isCreated());

        // Chuyển hồ sơ id=2 (thuộc tin FRESHER id=2) sang HIRED -> tin 2 đóng, FRESHER openJobs giảm còn 1
        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"HIRED\"}"))
                .andExpect(status().isOk());

        // Hồ sơ thuộc tin CLOSED MIDDLE (id=4) vẫn được tính vào applications của MIDDLE
        Job closedMiddle = jobRepository.findById(4L).orElseThrow();
        JobApplication middleApp = new JobApplication();
        middleApp.setJob(closedMiddle);
        middleApp.setCandidateEmail("devops@example.com");
        middleApp.setStatus("REJECTED");
        middleApp.setAppliedAt(LocalDateTime.now().withNano(0));
        applicationRepository.saveAndFlush(middleApp);

        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].level", contains("INTERN", "FRESHER", "JUNIOR", "MIDDLE")))
                .andExpect(jsonPath("$[*].openJobs", contains(1, 1, 1, 0)))
                .andExpect(jsonPath("$[*].applications", contains(1, 2, 1, 1)));
    }

    @Test
    void duLieuKhacMau_themTinVaDoiCapDoCapNhatDungLocVaStats() throws Exception {
        // Thêm tin OPEN và CLOSED bằng SQL trực tiếp để kiểm tra không viết cứng số liệu mẫu
        jdbcTemplate.update(
                "INSERT INTO jobs (title, company, level, skills, salary_min, salary_max, status, posted_at) "
                        + "VALUES ('Middle Java Lead', 'ABC', 'MIDDLE', 'Java,Spring', 30000000, 40000000, 'OPEN', CURRENT_DATE)");
        jdbcTemplate.update(
                "INSERT INTO jobs (title, company, level, skills, salary_min, salary_max, status, posted_at) "
                        + "VALUES ('Intern Closed Java', 'XYZ', 'INTERN', 'Java', 2000000, 3000000, 'CLOSED', CURRENT_DATE)");

        // Tìm skill=java chỉ lấy các tin OPEN (2 tin cũ + 1 tin Middle mới = 3, không lấy tin Intern CLOSED)
        mvc.perform(get("/api/jobs").param("skill", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        // Stats phản ánh đúng tin MIDDLE OPEN mới thêm (openJobs=1)
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].level", contains("INTERN", "FRESHER", "JUNIOR", "MIDDLE")))
                .andExpect(jsonPath("$[*].openJobs", contains(1, 2, 1, 1)));
    }
}
