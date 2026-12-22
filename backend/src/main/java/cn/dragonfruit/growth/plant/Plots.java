package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Audit;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

@Service
public class Plots {
    private final Store store;
    private final Audit audit;
    private final PlantAccess access;

    public Plots(Store store, Audit audit, PlantAccess access) {
        this.store = store;
        this.audit = audit;
        this.access = access;
    }

    public Object list(Actor actor, Page page, String keyword, String type, Boolean enabled, Long ownerId) {
        var scope = access.scope(actor);
        var where = new StringBuilder(" FROM plot p JOIN app_user u ON u.id=p.owner_id WHERE 1=1").append(scope.sql());
        var args = new ArrayList<>(Arrays.asList(scope.parameters()));
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (LOCATE(?,p.name)>0 OR LOCATE(?,p.plot_code)>0)");
            args.add(keyword.strip()); args.add(keyword.strip());
        }
        if (type != null && !type.isBlank()) { where.append(" AND p.plot_type=?"); args.add(validType(type)); }
        if (enabled != null) { where.append(" AND p.enabled=?"); args.add(enabled); }
        if (ownerId != null) { where.append(" AND p.owner_id=?"); args.add(ownerId); }
        long total = store.count("SELECT COUNT(*)" + where, args.toArray());
        args.add(page.pageSize()); args.add(page.offset());
        return page.result(store.views(store.rows("SELECT p.*,u.nickname AS owner_name" + where + " ORDER BY p.id DESC LIMIT ? OFFSET ?", args.toArray())), total);
    }

    public Map<String, Object> detail(long id) {
        return store.view(store.require("地块", "SELECT p.*,u.nickname AS owner_name FROM plot p JOIN app_user u ON u.id=p.owner_id WHERE p.id=?", id));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object create(Actor actor, PlantInput.Plot input) {
        if (input.ownerId() == null) throw Problem.invalid("请选择种植技术员");
        validateOwner(input.ownerId());
        if (input.plotCode() == null || !input.plotCode().matches("[A-Za-z0-9_-]{1,32}")) throw Problem.invalid("地块编号限字母、数字、短横线或下划线");
        long id = store.insert("INSERT INTO plot(plot_code,name,public_name,plot_type,location_description,owner_id,created_by) VALUES (?,?,?,?,?,?,?)",
                input.plotCode(), input.name().strip(), blankToNull(input.publicName()), validType(input.plotType()), text(input.locationDescription()), input.ownerId(), actor.id());
        audit.event(actor.id(), "CREATE_PLOT", "PLOT", id, null, id, Map.of("ownerId", input.ownerId()));
        return detail(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object edit(Actor actor, long id, PlantInput.Plot input) {
        var plot = lock(id);
        Problem.version(input.expectedVersion(), Store.number(plot.get("row_version")));
        store.update("UPDATE plot SET name=?, public_name=?, plot_type=?, location_description=?, row_version=row_version+1 WHERE id=?",
                input.name().strip(), blankToNull(input.publicName()), validType(input.plotType()), text(input.locationDescription()), id);
        audit.event(actor.id(), "EDIT_PLOT", "PLOT", id, null, id, Map.of());
        return detail(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object status(Actor actor, long id, PlantInput.Status input, String key) {
        var before = store.require("地块", "SELECT owner_id FROM plot WHERE id=?", id);
        long owner = Store.number(before.get("owner_id"));
        if (input.enabled()) validateOwner(owner);
        var plot = lock(id);
        return audit.once(actor, "CHANGE_PLOT_STATUS", "PLOT", id, null, key, input, () -> {
            Problem.version(input.expectedVersion(), Store.number(plot.get("row_version")));
            if (owner != Store.number(plot.get("owner_id"))) throw Problem.conflict("地块负责人已变更，请刷新后操作");
            if (!input.enabled() && store.count("SELECT COUNT(*) FROM planting_batch WHERE plot_id=? AND batch_status='ACTIVE'", id) > 0) {
                throw Problem.conflict("地块仍有在种批次，请先结束批次");
            }
            store.update("UPDATE plot SET enabled=?,row_version=row_version+1 WHERE id=?", input.enabled(), id);
            return detail(id);
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object reassign(Actor actor, long id, PlantInput.Reassign input, String key) {
        validateOwner(input.ownerId());
        var plot = lock(id);
        return audit.once(actor, "REASSIGN_REQUEST", "PLOT", id, null, key, input, () -> {
            Problem.version(input.expectedVersion(), Store.number(plot.get("row_version")));
            long previous = Store.number(plot.get("owner_id"));
            if (previous == input.ownerId()) throw Problem.invalid("请选择不同的负责人");
            store.update("UPDATE plot SET owner_id=?,row_version=row_version+1 WHERE id=?", input.ownerId(), id);
            var opened = store.rows("""
                    SELECT a.id FROM alert a JOIN planting_batch b ON b.id=a.batch_id
                    WHERE b.plot_id=? AND a.alert_status <> 'CLOSED' ORDER BY a.id FOR UPDATE
                    """, id);
            for (var alert : opened) {
                long alertId = Store.number(alert.get("id"));
                long delivery = store.count("SELECT COALESCE(MAX(delivery_no),1)+1 FROM in_app_message WHERE alert_id=?", alertId);
                store.update("UPDATE alert SET assignee_id=?,row_version=row_version+1 WHERE id=?", input.ownerId(), alertId);
                long messageId = store.insert("""
                        INSERT INTO in_app_message(alert_id,recipient_id,delivery_no,message_type,title,content)
                        VALUES (?,?,?,'ALERT_HANDOVER','地块预警交接',?)
                        """, alertId, input.ownerId(), delivery, plot.get("name") + "有待接办预警，原处理进度已保留。");
                audit.event(actor.id(), "HANDOVER_ALERT", "ALERT", alertId, alertId, messageId, Map.of("fromOwnerId", previous, "toOwnerId", input.ownerId()));
            }
            audit.event(actor.id(), "REASSIGN_PLOT", "PLOT", id, null, input.ownerId(),
                    Map.of("fromOwnerId", previous, "toOwnerId", input.ownerId(), "reason", input.reason().strip()));
            return detail(id);
        });
    }

    private void validateOwner(long id) {
        var user = store.require("技术员", "SELECT role_code,enabled FROM app_user WHERE id=? FOR UPDATE", id);
        if (!"TECHNICIAN".equals(user.get("role_code")) || !Store.truth(user.get("enabled"))) throw Problem.conflict("负责人须为已启用的种植技术员");
    }

    private Map<String, Object> lock(long id) {
        return store.require("地块", "SELECT * FROM plot WHERE id=? FOR UPDATE", id);
    }

    private String validType(String type) {
        if (!Set.of("GREENHOUSE", "FIELD").contains(type)) throw Problem.invalid("地块类型无效");
        return type;
    }

    private String blankToNull(String value) { return value == null || value.isBlank() ? null : value.strip(); }
    private String text(String value) { return value == null ? "" : value.strip(); }
}
