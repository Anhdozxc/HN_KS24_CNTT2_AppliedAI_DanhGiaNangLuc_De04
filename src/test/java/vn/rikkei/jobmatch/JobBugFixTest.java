package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.jobmatch.job.Job;
import vn.rikkei.jobmatch.job.JobRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class JobBugFixTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JobRepository jobRepository;

    @Test
    void b1_timTheoSkillKhopChuoiConKhongPhanBietHoaThuong() throws Exception {
        // skill=java phải khớp cả "Java,Spring Boot,SQL" và "JavaScript,React,CSS"
        mvc.perform(get("/api/jobs").param("skill", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[*].title",
                        contains("Thực tập sinh Java", "Fresher Frontend React")));

        mvc.perform(get("/api/jobs").param("skill", "JAVA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mvc.perform(get("/api/jobs").param("skill", "SQL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].title",
                        contains("Thực tập sinh Java", "Fresher Data Analyst")));

        mvc.perform(get("/api/jobs").param("skill", "Golang"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void b2_danhSachChiLayTinOpenVaChiTietVanTraTinClosed() throws Exception {
        // data.sql có 4 tin OPEN và 1 tin CLOSED (id=4, Middle DevOps)
        mvc.perform(get("/api/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content", hasSize(4)))
                .andExpect(jsonPath("$.content[*].title", not(hasItem("Middle DevOps"))))
                .andExpect(jsonPath("$.content[*].title", contains(
                        "Junior Backend Node.js",
                        "Thực tập sinh Java",
                        "Fresher Frontend React",
                        "Fresher Data Analyst")));

        mvc.perform(get("/api/jobs").param("level", "middle"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mvc.perform(get("/api/jobs").param("level", "fresher"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].title",
                        contains("Fresher Frontend React", "Fresher Data Analyst")));

        // Chi tiết tin CLOSED vẫn trả 200
        mvc.perform(get("/api/jobs/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Middle DevOps"))
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void b3_chanNopHoSoVaoTinDaDongVaThuTuKiemTra() throws Exception {
        // Tin 4 đang CLOSED -> 409 JOB_CLOSED
        mvc.perform(post("/api/jobs/4/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"ungvien.moi@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("JOB_CLOSED"));

        // Nếu tin đóng và ứng viên đã nộp trước đó -> vẫn ưu tiên JOB_CLOSED trước ALREADY_APPLIED
        Job job1 = jobRepository.findById(1L).orElseThrow();
        job1.setStatus("CLOSED");
        jobRepository.saveAndFlush(job1);
        mvc.perform(post("/api/jobs/1/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"an.nguyen@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("JOB_CLOSED"));

        // Tin mở nhưng trùng email -> 409 ALREADY_APPLIED
        mvc.perform(post("/api/jobs/2/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"AN.NGUYEN@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("ALREADY_APPLIED"));

        // Tin không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/jobs/9999/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"ungvien.moi@example.com\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // Body sai kiểm tra trước (kể cả trên tin đóng) -> 400 VALIDATION_FAILED
        mvc.perform(post("/api/jobs/4/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"khong-hop-le\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
    }

    @Test
    void saiContentTypeTra400KhongTra500() throws Exception {
        mvc.perform(post("/api/jobs/1/applications")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("{\"candidateEmail\":\"moi@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void phanTrangVaThamSoPageSizeKhongHopLe() throws Exception {
        mvc.perform(get("/api/jobs").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content", hasSize(2)));

        mvc.perform(get("/api/jobs").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(get("/api/jobs").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(get("/api/jobs").param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }
}
