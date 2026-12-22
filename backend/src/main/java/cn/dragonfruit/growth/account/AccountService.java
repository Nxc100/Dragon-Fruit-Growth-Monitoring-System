package cn.dragonfruit.growth.account;

import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Audit;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import cn.dragonfruit.growth.security.Tokens;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Locale;

@Service
public class AccountService {
    static final String FIELDS = "id, phone, email, nickname, role_code, enabled, must_change_password, avatar_version, row_version, "
            + "(avatar_path IS NOT NULL) AS has_avatar, created_at, updated_at";
    private static final String DUMMY_HASH = "$2a$10$0iBTTMSGKmn9hHzy85U8FOTSNQLaZIOhnD7qCfxMxt0CmxGqONrGK";
    private final Store store;
    private final PasswordEncoder passwords;
    private final Tokens tokens;
    private final Audit audit;

    public AccountService(Store store, PasswordEncoder passwords, Tokens tokens, Audit audit) {
        this.store = store;
        this.passwords = passwords;
        this.tokens = tokens;
        this.audit = audit;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object register(AccountInput.Register input) {
        confirm(input.password(), input.confirmPassword());
        String loginPhone = phone(input.phone());
        String loginEmail = email(input.email());
        requireContact(loginPhone, loginEmail);
        try {
            long id = store.insert("INSERT INTO app_user(phone,email,nickname,password_hash) VALUES (?,?,?,?)",
                    loginPhone, loginEmail, nickname(input.nickname()), passwords.encode(input.password()));
            audit.event(id, "REGISTER_USER", "USER", id, null, id, Map.of());
            return Map.of("id", Long.toString(id));
        } catch (DuplicateKeyException e) {
            throw duplicateContact();
        }
    }

    public Object login(AccountInput.Login input) {
        String identifier = input.identifier().strip();
        Map<String, Object> user = identifier.contains("@")
                ? store.first("SELECT * FROM app_user WHERE email=?", identifier.toLowerCase(Locale.ROOT))
                : store.first("SELECT * FROM app_user WHERE phone=?", identifier);
        boolean verified = input.password().getBytes(StandardCharsets.UTF_8).length <= 72
                && passwords.matches(input.password(), user == null ? DUMMY_HASH : user.get("password_hash").toString());
        if (user == null || !verified) throw Problem.unauthorized("账号或密码不正确");
        if (!Store.truth(user.get("enabled"))) throw Problem.unauthorized("账号已停用，请联系管理员");
        long id = Store.number(user.get("id"));
        return Map.of("token", tokens.issue(id, Store.number(user.get("session_version"))), "user", profile(id));
    }

    public Map<String, Object> profile(long id) {
        return store.view(store.require("账号", "SELECT " + FIELDS + " FROM app_user WHERE id=?", id));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object logout(Actor actor) {
        lockActor(actor);
        store.update("UPDATE app_user SET session_version=session_version+1 WHERE id=?", actor.id());
        audit.event(actor.id(), "LOGOUT", "USER", actor.id(), null, null, Map.of());
        return null;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object edit(Actor actor, AccountInput.Profile input) {
        lockActor(actor);
        store.update("UPDATE app_user SET nickname=?, row_version=row_version+1 WHERE id=?", nickname(input.nickname()), actor.id());
        audit.event(actor.id(), "UPDATE_PROFILE", "USER", actor.id(), null, null, Map.of());
        return profile(actor.id());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object contacts(Actor actor, AccountInput.Contacts input) {
        verifyPassword(input.currentPassword(), lockActor(actor));
        String loginPhone = phone(input.phone());
        String loginEmail = email(input.email());
        requireContact(loginPhone, loginEmail);
        try {
            store.update("UPDATE app_user SET phone=?, email=?, row_version=row_version+1 WHERE id=?", loginPhone, loginEmail, actor.id());
        } catch (DuplicateKeyException e) {
            throw duplicateContact();
        }
        audit.event(actor.id(), "UPDATE_CONTACTS", "USER", actor.id(), null, null, Map.of());
        return profile(actor.id());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object password(Actor actor, AccountInput.Password input) {
        var user = lockActor(actor);
        verifyPassword(input.currentPassword(), user);
        confirm(input.newPassword(), input.confirmPassword());
        if (input.newPassword().equals(input.currentPassword())) throw Problem.invalid("新密码必须与当前密码不同");
        store.update("""
                UPDATE app_user SET password_hash=?, must_change_password=0, session_version=session_version+1, row_version=row_version+1 WHERE id=?
                """, passwords.encode(input.newPassword()), actor.id());
        audit.event(actor.id(), "CHANGE_PASSWORD", "USER", actor.id(), null, null, Map.of());
        return null;
    }

    public String avatarPath(long id) {
        return (String) store.require("账号", "SELECT avatar_path FROM app_user WHERE id=?", id).get("avatar_path");
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public String changeAvatar(Actor actor, String key) {
        var row = lockActor(actor);
        store.update("UPDATE app_user SET avatar_path=?, avatar_version=avatar_version+1, row_version=row_version+1 WHERE id=?", key, actor.id());
        audit.event(actor.id(), "UPDATE_AVATAR", "USER", actor.id(), null, null, Map.of("custom", key != null));
        return (String) row.get("avatar_path");
    }

    private Map<String, Object> lockActor(Actor actor) {
        var user = store.require("账号", "SELECT * FROM app_user WHERE id=? FOR UPDATE", actor.id());
        if (!Store.truth(user.get("enabled")) || Store.number(user.get("session_version")) != actor.sessionVersion()) {
            throw Problem.unauthorized("登录会话已失效，请重新登录");
        }
        return user;
    }

    private void verifyPassword(String password, Map<String, Object> row) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72 || !passwords.matches(password, row.get("password_hash").toString())) {
            throw Problem.invalid("当前密码不正确");
        }
    }

    static String phone(String input) {
        if (input == null || input.isBlank()) return null;
        String value = input.strip();
        if (!value.matches("1[0-9]{10}")) throw Problem.invalid("请输入 11 位手机号");
        return value;
    }

    static String email(String input) {
        if (input == null || input.isBlank()) return null;
        String value = input.strip().toLowerCase(Locale.ROOT);
        if (value.length() > 254 || !value.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw Problem.invalid("请输入有效的邮箱地址");
        return value;
    }

    static void requireContact(String phone, String email) {
        if (phone == null && email == null) throw Problem.invalid("请至少保留一个手机号或邮箱");
    }

    static String nickname(String input) {
        String value = input == null ? "" : input.strip();
        int length = value.codePointCount(0, value.length());
        if (length < 2 || length > 20) throw Problem.invalid("昵称须为 2–20 个字符");
        return value;
    }

    static Problem duplicateContact() {
        return new Problem(409, "DUPLICATE_ACCOUNT", "手机号或邮箱已被使用", null);
    }

    private void confirm(String input, String confirmation) {
        if (!Objects.equals(input, confirmation)) throw Problem.invalid("两次输入的密码不一致");
        int length = input.codePointCount(0, input.length());
        if (length < 8 || length > 32 || input.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw Problem.invalid("密码须为 8–32 个字符，且 UTF-8 长度不超过 72 字节");
        }
    }
}
