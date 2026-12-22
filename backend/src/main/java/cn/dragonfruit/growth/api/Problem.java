package cn.dragonfruit.growth.api;

import java.util.Map;

public class Problem extends RuntimeException {
    public final int status;
    public final String code;
    public final Object data;

    public Problem(int status, String code, String message, Object data) {
        super(message);
        this.status = status;
        this.code = code;
        this.data = data;
    }

    public static Problem invalid(String message) {
        return new Problem(400, "INVALID_INPUT", message, null);
    }

    public static Problem unauthorized(String message) {
        return new Problem(401, "UNAUTHENTICATED", message, null);
    }

    public static Problem missing(String subject) {
        return new Problem(404, "NOT_FOUND", subject + "不存在或当前不可查看", null);
    }

    public static Problem conflict(String message) {
        return new Problem(409, "STATE_CONFLICT", message, null);
    }

    public static void version(Long expected, long version) {
        if (expected == null || expected != version) {
            throw new Problem(409, "STATE_CONFLICT", "数据已变化，请刷新后重新确认", Map.of("rowVersion", version));
        }
    }
}
