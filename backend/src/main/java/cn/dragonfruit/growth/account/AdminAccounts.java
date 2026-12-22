package cn.dragonfruit.growth.account;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Audit;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

@Service
public class AdminAccounts {
    private final Store store;
    private final AccountService accounts;
    private final PasswordEncoder passwords;
    private final Audit audit;
    private final SecureRandom random = new SecureRandom();

    public AdminAccounts(Store store, AccountService accounts, PasswordEncoder passwords, Audit audit) {
        this.store = store;
        this.accounts = accounts;
        this.passwords = passwords;
        this.audit = audit;
    }

    public Page.Result list(Page page, String keyword, String role, Boolean enabled) {
        var where = new StringBuilder(" WHERE 1=1");
        var args = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            String term = keyword.strip();
            where.append(" AND (LOCATE(?,phone) > 0 OR LOCATE(?,email) > 0 OR LOCATE(?,nickname) > 0)");
            args.add(term); args.add(term); args.add(term);
        }
        if (role != null && !role.isBlank()) { where.append(" AND role_code=?"); args.add(validRole(role)); }
        if (enabled != null) { where.append(" AND enabled=?"); args.add(enabled); }
        long total = store.count("SELECT COUNT(*) FROM app_user" + where, args.toArray());
        args.add(page.pageSize()); args.add(page.offset());
        return page.result(store.views(store.rows("SELECT " + AccountService.FIELDS + " FROM app_user" + where + " ORDER BY id DESC LIMIT ? OFFSET ?", args.toArray())), total);
    }

    public Object detail(long id) {
        var profile = accounts.profile(id);
        profile.put("plots", store.views(store.rows("SELECT id, plot_code, name, enabled FROM plot WHERE owner_id=? ORDER BY id", id)));
        return profile;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object create(Actor actor, AccountInput.NewUser input) {
        guard();
        String phone = AccountService.phone(input.phone());
        String email = AccountService.email(input.email());
        AccountService.requireContact(phone, email);
        String temporary = temporaryPassword();
        String role = validRole(input.roleCode());
        try {
            long id = store.insert("INSERT INTO app_user(phone,email,nickname,password_hash,role_code,must_change_password) VALUES (?,?,?,?,?,1)",
                    phone, email, AccountService.nickname(input.nickname()), passwords.encode(temporary), role);
            audit.event(actor.id(), "CREATE_USER", "USER", id, null, id, Map.of("role", role));
            return Map.of("user", accounts.profile(id), "temporaryPassword", temporary);
        } catch (DuplicateKeyException e) {
            throw AccountService.duplicateContact();
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object edit(Actor actor, long id, AccountInput.EditUser input) {
        lock(id, input.expectedVersion());
        store.update("UPDATE app_user SET nickname=?, row_version=row_version+1 WHERE id=?", AccountService.nickname(input.nickname()), id);
        audit.event(actor.id(), "UPDATE_USER", "USER", id, null, id, Map.of());
        return accounts.profile(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object role(Actor actor, long id, AccountInput.Role input) {
        guard();
        var row = lock(id, input.expectedVersion());
        String current = row.get("role_code").toString();
        String replacement = validRole(input.roleCode());
        if (replacement.equals(current)) return accounts.profile(id);
        protect(actor, id, row);
        if ("TECHNICIAN".equals(current)) checkPlots(id);
        store.update("UPDATE app_user SET role_code=?,session_version=session_version+1,row_version=row_version+1 WHERE id=?", replacement, id);
        audit.event(actor.id(), "CHANGE_USER_ROLE", "USER", id, null, id, Map.of("fromRole", current, "toRole", replacement));
        return accounts.profile(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object status(Actor actor, long id, AccountInput.Status input) {
        guard();
        var row = lock(id, input.expectedVersion());
        if (input.enabled() == Store.truth(row.get("enabled"))) return accounts.profile(id);
        if (!input.enabled()) {
            protect(actor, id, row);
            checkPlots(id);
        }
        store.update("UPDATE app_user SET enabled=?,session_version=session_version+1,row_version=row_version+1 WHERE id=?", input.enabled(), id);
        audit.event(actor.id(), "CHANGE_USER_STATUS", "USER", id, null, id, Map.of("enabled", input.enabled()));
        return accounts.profile(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object reset(Actor actor, long id, AccountInput.Reset input) {
        lock(id, input.expectedVersion());
        String temporary = temporaryPassword();
        store.update("UPDATE app_user SET password_hash=?,must_change_password=1,session_version=session_version+1,row_version=row_version+1 WHERE id=?",
                passwords.encode(temporary), id);
        audit.event(actor.id(), "RESET_PASSWORD", "USER", id, null, id, Map.of());
        return Map.of("user", accounts.profile(id), "temporaryPassword", temporary);
    }

    private Map<String, Object> lock(long id, Long version) {
        var target = store.require("账号", "SELECT id, role_code, enabled, row_version FROM app_user WHERE id=? FOR UPDATE", id);
        Problem.version(version, Store.number(target.get("row_version")));
        return target;
    }

    private void guard() {
        store.require("管理员配置", "SELECT id FROM operation_log WHERE id=1 AND action_code='ADMIN_ROSTER_GUARD' FOR UPDATE");
    }

    private void protect(Actor actor, long id, Map<String, Object> row) {
        if (id == actor.id()) throw Problem.conflict("请由其他管理员操作当前账号");
        if (Store.truth(row.get("enabled")) && "ADMIN".equals(row.get("role_code"))
                && store.count("SELECT COUNT(*) FROM app_user WHERE role_code='ADMIN' AND enabled=1") <= 1) {
            throw Problem.conflict("请至少保留一名启用的管理员");
        }
    }

    private void checkPlots(long id) {
        if (store.count("SELECT COUNT(*) FROM plot WHERE owner_id=? AND enabled=1", id) > 0) {
            throw Problem.conflict("账号仍负责启用地块，请先转派地块");
        }
    }

    private String validRole(String role) {
        if (!Set.of("ADMIN", "TECHNICIAN", "USER").contains(role)) throw Problem.invalid("角色无效");
        return role;
    }

    private String temporaryPassword() {
        byte[] secret = new byte[15];
        random.nextBytes(secret);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    }
}
