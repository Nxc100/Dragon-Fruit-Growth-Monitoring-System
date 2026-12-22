package cn.dragonfruit.growth.api;

public record Reply(String code, String message, Object data) {
    public static Reply ok(Object data) {
        return new Reply("OK", "操作成功", data);
    }
}
