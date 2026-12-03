package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.jobmatch.application.ApplicationRepository;
import vn.rikkei.jobmatch.application.JobApplication;
import vn.rikkei.jobmatch.job.Job;
import vn.rikkei.jobmatch.job.JobRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ApplicationStatusTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Test
    void patch_du4ChuyenHopLeVaHiredDongTin() throws Exception {
        // 1. SUBMITTED -> REVIEWING (application id=1 thuộc job 1 đang SUBMITTED)
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REVIEWING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("REVIEWING"));

        // 2. REVIEWING -> HIRED: đóng luôn job 1 trong cùng transaction
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"HIRED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HIRED"));

        mvc.perform(get("/api/jobs/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        // Nộp hồ sơ mới vào job 1 sau khi đã HIRED phải bị 409 JOB_CLOSED
        mvc.perform(post("/api/jobs/1/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"new.candidate@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("JOB_CLOSED"));

        // 3. SUBMITTED -> REJECTED (application id=3 thuộc job 2 đang SUBMITTED)
        mvc.perform(patch("/api/applications/3/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REJECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // 4. REVIEWING -> REJECTED (application id=2 thuộc job 2 đang REVIEWING)
        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REJECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void patch_chuyenSaiTra409InvalidTransition() throws Exception {
        // SUBMITTED không thể sang HIRED hoặc chính SUBMITTED
        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"HIRED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));

        mvc.perform(patch("/api/applications/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUBMITTED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));

        // REVIEWING (id=2) không thể về SUBMITTED hoặc chính REVIEWING
        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUBMITTED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));

        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REVIEWING\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));

        // REJECTED không đi đâu được nữa
        mvc.perform(patch("/api/applications/3/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REJECTED\"}"))
                .andExpect(status().isOk());

        for (String next : new String[]{"SUBMITTED", "REVIEWING", "REJECTED", "HIRED"}) {
            mvc.perform(patch("/api/applications/3/status")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + next + "\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
        }

        // HIRED không đi đâu được nữa
        mvc.perform(patch("/api/applications/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"HIRED\"}"))
                .andExpect(status().isOk());

        for (String next : new String[]{"SUBMITTED", "REVIEWING", "REJECTED", "HIRED"}) {
            mvc.perform(patch("/api/applications/2/status")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + next + "\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
        }
    }

    @Test
    void patch_validation400VaNotFound404() throws Exception {
        // Thiếu hoặc sai format status -> 400 VALIDATION_FAILED (trước cả 404)
        for (String body : new String[]{
                "{}",
                "{\"status\":\"\"}",
                "{\"status\":\"   \"}",
                "{\"status\":\"reviewing\"}",
                "{\"status\":\"UNKNOWN\"}"
        }) {
            mvc.perform(patch("/api/applications/9999/status")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
        }

        // Id không tồn tại -> 404 NOT_FOUND
        mvc.perform(patch("/api/applications/9999/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REVIEWING\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void getApplications_thuTuLocStatusVaCacTruongHopBien() throws Exception {
        // Job 2 có 2 hồ sơ: id=2 (-50h, REVIEWING), id=3 (-10h, SUBMITTED) -> sắp appliedAt tăng
        mvc.perform(get("/api/jobs/2/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].id", contains(2, 3)))
                .andExpect(jsonPath("$[0].jobId").value(2))
                .andExpect(jsonPath("$[0].jobTitle").value("Fresher Frontend React"))
                .andExpect(jsonPath("$[0].candidateEmail").value("an.nguyen@example.com"));

        // status rỗng hoặc toàn khoảng trắng coi như không lọc
        mvc.perform(get("/api/jobs/2/applications").param("status", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mvc.perform(get("/api/jobs/2/applications").param("status", "   "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // Lọc theo status hợp lệ
        mvc.perform(get("/api/jobs/2/applications").param("status", "SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(3));

        mvc.perform(get("/api/jobs/2/applications").param("status", "REVIEWING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(2));

        // Khi appliedAt bằng nhau thì id tăng dần
        Job job3 = jobRepository.findById(3L).orElseThrow();
        LocalDateTime sameTime = LocalDateTime.of(2026, 5, 1, 10, 0, 0);
        JobApplication appA = new JobApplication();
        appA.setJob(job3);
        appA.setCandidateEmail("a@example.com");
        appA.setStatus("SUBMITTED");
        appA.setAppliedAt(sameTime);
        JobApplication savedA = applicationRepository.saveAndFlush(appA);

        JobApplication appB = new JobApplication();
        appB.setJob(job3);
        appB.setCandidateEmail("b@example.com");
        appB.setStatus("SUBMITTED");
        appB.setAppliedAt(sameTime);
        JobApplication savedB = applicationRepository.saveAndFlush(appB);

        mvc.perform(get("/api/jobs/3/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(savedA.getId().intValue(), savedB.getId().intValue())));

        // Tin chưa có hồ sơ -> 200 và []
        mvc.perform(get("/api/jobs/5/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // Tin đã đóng (id=4) vẫn xem được hồ sơ
        mvc.perform(get("/api/jobs/4/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // Nộp hồ sơ mới vào job 5 rồi kiểm tra id từ JSON response (không giả định id kế tiếp)
        MvcResult postRes = mvc.perform(post("/api/jobs/5/applications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"new5@example.com\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode created = objectMapper.readTree(postRes.getResponse().getContentAsString());
        long createdId = created.get("id").asLong();
        mvc.perform(get("/api/jobs/5/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(createdId));

        // status lạ hoặc chữ thường -> 400 BAD_REQUEST
        mvc.perform(get("/api/jobs/2/applications").param("status", "submitted"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(get("/api/jobs/2/applications").param("status", "INVALID"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Tin không tồn tại -> 404 NOT_FOUND (kiểm tra 404 trước status lạ 400)
        mvc.perform(get("/api/jobs/9999/applications").param("status", "INVALID"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }
}
