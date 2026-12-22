package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.security.Actor;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AssistantLanguageTest {
    private final String endpoint = "http://127.0.0.1:8081/internal/v1/assistant-command";
    private final Actor actor = new Actor(1, "USER", 1, false);
    private final AssistantLanguage language = new AssistantLanguage(true, "http://127.0.0.1:8081", 1000);
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(
            (RestTemplate) ReflectionTestUtils.getField(language, "client")).build();
    private final GrowthAssistant.Answer help = GrowthAssistant.Answer.of(
            "HELP", "试试「查询公开批次」。", List.of(), null);

    @Test
    void returnsModelReplyAndPassesRecentConversation() {
        server.expect(requestTo(endpoint))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.text").value("你是谁"))
                .andExpect(jsonPath("$.history[0].question").value("你好"))
                .andRespond(withSuccess("""
                        {"command":"","reply":"我是火龙果生长监测系统的 AI 助手。"}
                        """, MediaType.APPLICATION_JSON));

        var history = List.of(new GrowthAssistant.Exchange("你好", "你好，请问需要什么帮助？"));
        var answer = language.respond(actor, new GrowthAssistant.Message("你是谁", null, history), help);
        assertEquals("CHAT", answer.status());
        assertEquals("我是火龙果生长监测系统的 AI 助手。", answer.text());
        assertNull(answer.suggestion());
        server.verify();
    }

    @Test
    void returnsRoleHelpWhenModelServiceIsUnavailable() {
        server.expect(requestTo(endpoint)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        var answer = language.respond(actor, new GrowthAssistant.Message("你是谁", null, null), help);
        assertEquals(help, answer);
        server.verify();
    }
}
