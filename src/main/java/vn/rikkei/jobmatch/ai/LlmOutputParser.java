package vn.rikkei.jobmatch.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.rikkei.jobmatch.common.BusinessException;
import vn.rikkei.jobmatch.job.Job;

@Component
public class LlmOutputParser {

    private static final int MAX_SKILLS = 20;
    private static final Set<String> VALID_LEVELS = Set.of("INTERN", "FRESHER", "JUNIOR", "MIDDLE");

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

        List<String> skills = cleanSkills(root.get("skills"));
        String level = cleanLevel(root.get("level"));
        List<MatchResponse.MatchItem> matches = cleanMatches(matchesNode, openJobs, limit);
        return new MatchResponse(skills, level, matches, model);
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
            // Dùng isTextual() để tránh NullNode.asText() trả về chuỗi "null"
            if (!contentNode.isTextual() || contentNode.asText().isBlank()) {
                throw badOutput();
            }
            return contentNode.asText();
        } catch (JsonProcessingException ex) {
            throw badOutput();
        }
    }

    private JsonNode parseJsonObject(String content) {
        String trimmed = content.trim();
        JsonNode direct = tryReadObject(trimmed);
        if (direct != null) {
            return direct;
        }
        // Tách đoạn JSON nằm giữa '{' đầu tiên và '}' cuối cùng để xử lý khối ```json hoặc chữ thừa
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw badOutput();
        }
        JsonNode extracted = tryReadObject(trimmed.substring(start, end + 1));
        if (extracted == null) {
            throw badOutput();
        }
        return extracted;
    }

    private JsonNode tryReadObject(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            return node != null && node.isObject() ? node : null;
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private List<String> cleanSkills(JsonNode skillsNode) {
        if (skillsNode == null || !skillsNode.isArray()) {
            return List.of();
        }
        List<String> skills = new ArrayList<>();
        Set<String> seenLower = new HashSet<>();
        for (JsonNode item : skillsNode) {
            if (!item.isTextual()) {
                continue;
            }
            String value = item.asText().trim();
            if (value.isEmpty()) {
                continue;
            }
            if (seenLower.add(value.toLowerCase(Locale.ROOT))) {
                skills.add(value);
                if (skills.size() == MAX_SKILLS) {
                    break;
                }
            }
        }
        return List.copyOf(skills);
    }

    private String cleanLevel(JsonNode levelNode) {
        if (levelNode == null || !levelNode.isTextual()) {
            return null;
        }
        String candidate = levelNode.asText().trim().toUpperCase(Locale.ROOT);
        return VALID_LEVELS.contains(candidate) ? candidate : null;
    }

    private List<MatchResponse.MatchItem> cleanMatches(JsonNode matchesNode, List<Job> openJobs, int limit) {
        Map<Long, Job> openJobById = openJobs.stream()
                .collect(Collectors.toMap(Job::getId, Function.identity()));
        List<MatchResponse.MatchItem> cleaned = new ArrayList<>();
        Set<Long> seenJobIds = new HashSet<>();

        for (JsonNode item : matchesNode) {
            if (!item.isObject()) {
                continue;
            }
            JsonNode idNode = item.get("jobId");
            if (idNode == null || !idNode.isIntegralNumber() || !idNode.canConvertToLong()) {
                continue;
            }
            long jobId = idNode.asLong();
            // Loại bỏ id bịa hoặc id tin CLOSED vì không nằm trong danh sách tin OPEN lấy từ DB
            Job job = openJobById.get(jobId);
            if (job == null || !seenJobIds.add(jobId)) {
                continue;
            }
            int score = clampScore(item.get("score"));
            JsonNode reasonNode = item.get("reason");
            String reason = (reasonNode != null && reasonNode.isTextual()) ? reasonNode.asText().trim() : "";
            cleaned.add(new MatchResponse.MatchItem(job.getId(), job.getTitle(), job.getCompany(), score, reason));
        }

        cleaned.sort(Comparator.comparingInt(MatchResponse.MatchItem::score).reversed()
                .thenComparingLong(MatchResponse.MatchItem::jobId));
        if (cleaned.size() > limit) {
            return List.copyOf(cleaned.subList(0, limit));
        }
        return List.copyOf(cleaned);
    }

    private int clampScore(JsonNode scoreNode) {
        if (scoreNode == null || !scoreNode.isNumber()) {
            return 0;
        }
        double raw = scoreNode.asDouble();
        if (!Double.isFinite(raw)) {
            return 0;
        }
        // Tính và kẹp bằng kiểu long trước khi ép sang int để tránh tràn số
        long rounded = Math.round(raw);
        return (int) Math.max(0L, Math.min(100L, rounded));
    }

    private BusinessException badOutput() {
        return new BusinessException(HttpStatus.BAD_GATEWAY, "AI_BAD_OUTPUT",
                "Đầu ra từ dịch vụ AI không hợp lệ");
    }
}
