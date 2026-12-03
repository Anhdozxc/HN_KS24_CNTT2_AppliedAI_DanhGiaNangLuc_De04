package vn.rikkei.jobmatch.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.rikkei.jobmatch.common.BusinessException;

@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String endpoint;
    private final String apiKey;
    private final String model;
    private final Duration timeout;

    public LlmClient(ObjectMapper objectMapper,
                     @Value("${llm.base-url}") String baseUrl,
                     @Value("${llm.api-key}") String apiKey,
                     @Value("${llm.model}") String model,
                     @Value("${llm.timeout-seconds}") long timeoutSeconds) {
        this.objectMapper = objectMapper;
        this.endpoint = normalizeBaseUrl(baseUrl) + "/chat/completions";
        this.apiKey = apiKey == null ? "" : apiKey;
        this.model = model;
        this.timeout = Duration.ofSeconds(Math.max(1L, timeoutSeconds));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(this.timeout)
                .build();
    }

    public String chatCompletions(String systemPrompt, String userPrompt) {
        try {
            ChatRequest payload = new ChatRequest(
                    model,
                    0.2,
                    Map.of("type", "json_object"),
                    List.of(
                            new ChatMessage("system", systemPrompt),
                            new ChatMessage("user", userPrompt)
                    )
            );
            String requestJson = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() == 429) {
                long waitSeconds = parseRetryAfterSeconds(response);
                log.warn("Dich vu LLM gioi han tan suat 429, cho {} giay roi thu lai", waitSeconds);
                if (waitSeconds > 0) {
                    Thread.sleep(waitSeconds * 1000L);
                }
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Dich vu LLM tra ma HTTP {}", response.statusCode());
                throw unavailable();
            }
            return response.body();
        } catch (BusinessException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (Exception ex) {
            log.warn("Loi ket noi dich vu LLM: {}", ex.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private long parseRetryAfterSeconds(HttpResponse<String> response) {
        String header = response.headers().firstValue("Retry-After").orElse(null);
        if (header == null || header.isBlank()) {
            return 1L;
        }
        try {
            long seconds = Long.parseLong(header.trim());
            if (seconds < 0) {
                return 1L;
            }
            return Math.min(3L, seconds);
        } catch (NumberFormatException ex) {
            // Retry-After không phải số giây hợp lệ thì chờ mặc định 1 giây
            return 1L;
        }
    }

    private static BusinessException unavailable() {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE",
                "Dịch vụ AI tạm thời không phản hồi");
    }

    private static String normalizeBaseUrl(String baseUrl) {
        String s = baseUrl == null ? "" : baseUrl.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    record ChatRequest(String model, double temperature, Map<String, String> response_format,
                       List<ChatMessage> messages) {
    }

    record ChatMessage(String role, String content) {
    }
}
