package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class JobBugFixTest {

    @Autowired
    private MockMvc mvc;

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
}
