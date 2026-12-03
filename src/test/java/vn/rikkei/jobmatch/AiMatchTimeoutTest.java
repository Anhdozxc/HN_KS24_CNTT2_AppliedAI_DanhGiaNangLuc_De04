package vn.rikkei.jobmatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class AiMatchTimeoutTest {

    private static FakeLlm fakeLlm;

    @Autowired
    private MockMvc mvc;

    @BeforeAll
    static void startFakeLlm() throws IOException {
        fakeLlm = new FakeLlm();
    }

    @AfterAll
    static void stopFakeLlm() {
        if (fakeLlm != null) {
            fakeLlm.stop();
        }
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("llm.base-url", () -> fakeLlm.baseUrl());
        registry.add("llm.api-key", () -> "test-key");
        registry.add("llm.model", () -> "fake-model");
        registry.add("llm.timeout-seconds", () -> "1");
    }

    @Test
    void timeoutTra503NhanhChongVaKhongThuLai() throws Exception {
        fakeLlm.reset();
        fakeLlm.enqueue(200, "{}", 3000L, null);

        String body = "{\"cv\":\"Ung vien co kinh nghiem Java, Spring Boot, SQL, Git va Docker trong du an thuc te.\"}";
        long start = System.currentTimeMillis();
        mvc.perform(post("/api/ai/match")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("AI_UNAVAILABLE"));
        long elapsed = System.currentTimeMillis() - start;

        assertTrue(elapsed < 3500L, "Timeout quá chậm: " + elapsed + "ms");
        assertEquals(1, fakeLlm.getCallCount());
    }
}
