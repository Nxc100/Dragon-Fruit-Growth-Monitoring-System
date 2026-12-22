package cn.dragonfruit.growth.db;

import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.security.Actor;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class Audit {
    private final Store store;

    public Audit(Store store) {
        this.store = store;
    }

    public void event(Long actor, String action, String type, long target, Long alert, Long result, Object detail) {
        store.update("""
                INSERT INTO operation_log(actor_id, action_code, target_type, target_id, alert_id, result_id, detail)
                VALUES (?,?,?,?,?,?,?)
                """, actor, action, type, target, alert, result, store.encode(detail));
    }

    /** Runs with the owning business transaction, after the current object authorization check. */
    public Object once(Actor actor, String action, String type, long target, Long alert, String key, Object body, Supplier<Object> work) {
        String requestKey = normalizedKey(key);
        byte[] hash = digest(store.encode(body));
        store.update("""
                INSERT INTO operation_log(actor_id, action_code, target_type, target_id, alert_id, idempotency_key, request_hash, result_status)
                VALUES (?,?,?,?,?,?,?,'PENDING') ON DUPLICATE KEY UPDATE id = id
                """, actor.id(), action, type, target, alert, requestKey, hash);
        var row = store.require("请求记录", """
                SELECT id, request_hash, result_status, result_snapshot FROM operation_log
                WHERE actor_id=? AND action_code=? AND target_type=? AND target_id=? AND idempotency_key=? FOR UPDATE
                """, actor.id(), action, type, target, requestKey);
        if (!Arrays.equals(hash, (byte[]) row.get("request_hash"))) {
            throw new Problem(409, "IDEMPOTENCY_CONFLICT", "该请求编号已绑定其他输入，请重新确认", null);
        }
        if ("SUCCESS".equals(row.get("result_status"))) return store.decode(row.get("result_snapshot"));
        Object result = work.get();
        Long resultId = null;
        if (result instanceof Map<?, ?> map && map.get("id") != null) resultId = Long.parseLong(map.get("id").toString());
        if (result instanceof JsonNode node && node.hasNonNull("id")) resultId = Long.parseLong(node.get("id").asText());
        if (resultId == null && result instanceof Map<?, ?> map && map.get("recordId") != null) resultId = Long.parseLong(map.get("recordId").toString());
        store.update("UPDATE operation_log SET result_status='SUCCESS', result_id=?, result_snapshot=? WHERE id=?",
                resultId, store.encode(result), row.get("id"));
        return result;
    }

    private String normalizedKey(String key) {
        if (key == null) throw Problem.invalid("缺少请求编号，请重新确认");
        try {
            var normalized = UUID.fromString(key).toString();
            if (normalized.equalsIgnoreCase(key)) return normalized;
        } catch (IllegalArgumentException ignored) {
            // An idempotency key is a UUID, not an arbitrary per-request label.
        }
        throw Problem.invalid("请求编号格式无效");
    }

    private byte[] digest(String input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
