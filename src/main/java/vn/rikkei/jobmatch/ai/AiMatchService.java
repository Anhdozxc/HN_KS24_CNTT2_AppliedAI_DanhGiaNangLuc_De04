package vn.rikkei.jobmatch.ai;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AiMatchService {

    private final String model;

    public AiMatchService(@Value("${llm.model}") String model) {
        this.model = model;
    }

    public MatchResponse match(MatchRequest req) {
        int limit = req.limit() == null ? 3 : req.limit();
        // Khung ban đầu sẽ được nối với LlmClient và LlmOutputParser ở bước tiếp theo
        return new MatchResponse(List.of(), null, List.of(), model);
    }
}
