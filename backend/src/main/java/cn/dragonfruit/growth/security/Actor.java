package cn.dragonfruit.growth.security;

public record Actor(long id, String role, long sessionVersion, boolean mustChangePassword) {
    public boolean admin() {
        return "ADMIN".equals(role);
    }
}
