package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.ApiErrors;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.api.Reply;
import cn.dragonfruit.growth.security.Actor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import javax.validation.Valid;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {
    private final GrowthAssistant assistant;
    private final AssistantLanguage language;
    private final ObjectMapper json;
    private final ApiErrors errors;

    public AssistantController(GrowthAssistant assistant, AssistantLanguage language, ObjectMapper json, ApiErrors errors) {
        this.assistant = assistant;
        this.language = language;
        this.json = json;
        this.errors = errors;
    }

    @PostMapping("/messages")
    public Reply ask(@AuthenticationPrincipal Actor actor, @Valid @RequestBody GrowthAssistant.Message body,
                     @RequestHeader("Idempotency-Key") String key) {
        return Reply.ok(answer(actor, body, key));
    }

    @PostMapping("/messages/stream")
    public ResponseEntity<StreamingResponseBody> stream(@AuthenticationPrincipal Actor actor,
            @Valid @RequestBody GrowthAssistant.Message body, @RequestHeader("Idempotency-Key") String key) {
        StreamingResponseBody stream = output -> {
            event(output, Map.of("type", "start"));
            GrowthAssistant.Answer result;
            try {
                result = answer(actor, body, key);
            } catch (Problem e) {
                errorEvent(output, errors.business(e));
                return;
            } catch (DataIntegrityViolationException | TransientDataAccessException e) {
                errorEvent(output, errors.conflict(e));
                return;
            } catch (RuntimeException e) {
                errorEvent(output, errors.unexpected(e));
                return;
            }
            int[] text = result.text().codePoints().toArray();
            for (int start = 0; start < text.length; start += 12) {
                event(output, Map.of("type", "delta", "text", new String(text, start, Math.min(12, text.length - start))));
            }
            event(output, Map.of("type", "done", "answer", result));
        };
        return ResponseEntity.ok()
                .contentType(new MediaType("application", "x-ndjson", StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .header("X-Accel-Buffering", "no")
                .body(stream);
    }

    private GrowthAssistant.Answer answer(Actor actor, GrowthAssistant.Message body, String key) {
        var result = assistant.ask(actor, body, key);
        if ("HELP".equals(result.status()) && body.expectedVersion() == null && !actor.mustChangePassword()) {
            result = language.respond(actor, body, result);
        }
        return result;
    }

    private void errorEvent(OutputStream output, ResponseEntity<Reply> error) throws IOException {
        event(output, Map.of("type", "error", "status", error.getStatusCodeValue(), "error", error.getBody()));
    }

    private void event(OutputStream output, Object event) throws IOException {
        output.write(json.writeValueAsBytes(event));
        output.write('\n');
        output.flush();
    }
}
