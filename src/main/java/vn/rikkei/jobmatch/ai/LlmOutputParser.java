package vn.rikkei.jobmatch.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.rikkei.jobmatch.common.BusinessException;
import vn.rikkei.jobmatch.job.Job;

@Component
public class LlmOutputParser {

    private final ObjectMapper objectMapper;

    public LlmOutputParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public MatchResponse parse(String rawResponseBody, List<Job> openJobs, int limit, String model) {
        String content = extractContent(rawResponseBody);
        JsonNode root = parseJsonObject(content);
        JsonNode matchesNode = root.get("matches");
        if (matchesNode == null || !matchesNode.isArray()) {
            throw badOutput();
        }

        List<String> skills = new ArrayList<>();
        JsonNode skillsNode = root.get("skills");
        if (skillsNode != null && skillsNode.isArray()) {
            for (JsonNode item : skillsNode) {
                if (item.isTextual()) {
                    String s = item.asText().trim();
                    if (!s.isEmpty()) {
                        skills.add(s);
                    }
                }
            }
        }

        JsonNode levelNode = root.get("level");
        String level = (levelNode != null && levelNode.isTextual()) ? levelNode.asText().trim().toUpperCase() : null;

        Map<Long, Job> openJobById = openJobs.stream()
                .collect(Collectors.toMap(Job::getId, Function.identity()));
        List<MatchResponse.MatchItem> matches = new ArrayList<>();
        for (JsonNode item : matchesNode) {
            if (!item.isObject()) {
                continue;
            }
            JsonNode idNode = item.get("jobId");
            if (idNode == null || !idNode.isIntegralNumber() || !idNode.canConvertToLong()) {
                continue;
            }
            Job job = openJobById.get(idNode.asLong());
            if (job == null) {
                continue;
            }
            JsonNode scoreNode = item.get("score");
            int score = (scoreNode != null && scoreNode.isNumber()) ? (int) Math.round(scoreNode.asDouble()) : 0;
            JsonNode reasonNode = item.get("reason");
            String reason = (reasonNode != null && reasonNode.isTextual()) ? reasonNode.asText().trim() : "";
            matches.add(new MatchResponse.MatchItem(job.getId(), job.getTitle(), job.getCompany(), score, reason));
        }

        return new MatchResponse(List.copyOf(skills), level, List.copyOf(matches), model);
    }

    private String extractContent(String rawResponseBody) {
        if (rawResponseBody == null || rawResponseBody.isBlank()) {
            throw badOutput();
        }
        try {
            JsonNode root = objectMapper.readTree(rawResponseBody);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                throw badOutput();
            }
            JsonNode contentNode = choices.get(0).path("message").path("content");
            if (!contentNode.isTextual() || contentNode.asText().isBlank()) {
                throw badOutput();
            }
            return contentNode.asText();
        } catch (JsonProcessingException ex) {
            throw badOutput();
        }
    }

    private JsonNode parseJsonObject(String content) {
        try {
            JsonNode node = objectMapper.readTree(content.trim());
            if (node != null && node.isObject()) {
                return node;
            }
            throw badOutput();
        } catch (JsonProcessingException ex) {
            throw badOutput();
        }
    }

    private BusinessException badOutput() {
        return new BusinessException(HttpStatus.BAD_GATEWAY, "AI_BAD_OUTPUT",
                "Đầu ra từ dịch vụ AI không hợp lệ");
    }
}
