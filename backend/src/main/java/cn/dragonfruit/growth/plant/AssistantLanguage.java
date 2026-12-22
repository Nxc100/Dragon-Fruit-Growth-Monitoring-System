package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.security.Actor;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

@Service
public class AssistantLanguage {
    private final boolean enabled;
    private final String endpoint;
    private final RestTemplate client;

    public AssistantLanguage(@Value("${DFG_ASSISTANT_LIVE:true}") boolean enabled,
                             @Value("${dfg.ai-base-url}") String baseUrl,
                             @Value("${DFG_ASSISTANT_AI_READ_TIMEOUT:6500}") int readTimeout) {
        this.enabled = enabled;
        endpoint = baseUrl.replaceAll("/+$", "") + "/internal/v1/assistant-command";
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(500);
        factory.setReadTimeout(readTimeout);
        client = new RestTemplate(factory);
    }

    public GrowthAssistant.Answer respond(Actor actor, GrowthAssistant.Message message, GrowthAssistant.Answer help) {
        if (!enabled) return help;
        var examples = switch (actor.role()) {
            case "ADMIN" -> List.of("查询品种", "新增品种 红玉", "修改品种 18：红肉新品种", "停用品种 18", "查看待办预警", "生成监测简报");
            case "TECHNICIAN" -> List.of("登记巡查 批次 101：检查支架", "修改农事记录 32：完成支架加固", "作废农事记录 32：重复登记",
                    "查询农事记录", "查看待办预警", "生成监测简报", "解读观测 125");
            case "USER" -> List.of("查询公开批次：红心火龙果", "查看我的收藏", "收藏批次 101", "修改收藏 101：下周复查", "取消收藏 101");
            default -> List.<String>of();
        };
        if (examples.isEmpty()) return help;
        try {
            var history = message.history() == null ? List.of() : message.history();
            var request = Map.of("text", message.text(), "role", actor.role(), "examples", examples, "history", history);
            var result = client.postForObject(endpoint, request, JsonNode.class);
            if (result == null) return help;
            String reply = result.path("reply").asText("").strip();
            if (reply.length() > 2000) return help;
            String suggestion = result.path("command").asText("").strip();
            if (!suggestion.isBlank() && suggestion.length() <= 1050 && suggestion.lines().count() == 1
                    && !suggestion.equals("NONE") && !suggestion.equals(message.text().strip())) {
                return new GrowthAssistant.Answer("SUGGESTION", "请核对下方指令。发送后，系统会按当前账号的权限办理。",
                        List.of(), null, null, suggestion);
            }
            if (!reply.isEmpty()) return GrowthAssistant.Answer.of("CHAT", reply, List.of(), null);
        } catch (RestClientException ignored) {
            // Keep the role-specific command hints available while the model is offline.
        }
        return help;
    }
}
