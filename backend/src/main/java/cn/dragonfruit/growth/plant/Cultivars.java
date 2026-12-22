package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Audit;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Map;

@Service
public class Cultivars {
    private final Store store;
    private final Audit audit;

    public Cultivars(Store store, Audit audit) {
        this.store = store;
        this.audit = audit;
    }

    public Page.Result list(Page page, String keyword, Boolean enabled) {
        var sql = new StringBuilder(" FROM cultivar c WHERE 1=1");
        var args = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) { sql.append(" AND LOCATE(?,c.name)>0"); args.add(keyword.strip()); }
        if (enabled != null) { sql.append(" AND c.enabled=?"); args.add(enabled); }
        long total = store.count("SELECT COUNT(*)" + sql, args.toArray());
        args.add(page.pageSize()); args.add(page.offset());
        return page.result(store.views(store.rows("SELECT c.*" + sql + " ORDER BY c.id DESC LIMIT ? OFFSET ?", args.toArray())), total);
    }

    public Map<String, Object> detail(long id) {
        var result = store.view(store.require("品种", "SELECT * FROM cultivar WHERE id=?", id));
        result.put("thresholds", thresholds(id));
        return result;
    }

    public Object thresholds(long id) {
        store.require("品种", "SELECT id FROM cultivar WHERE id=?", id);
        var row = current(id);
        return row == null ? Map.of("configVersion", 0, "baseRanges", Map.of(), "stageOverrides", Map.of(), "effectiveRanges", Map.of()) : store.view(row);
    }

    Map<String, Object> current(long id) {
        return store.first("SELECT * FROM threshold_config WHERE cultivar_id=? ORDER BY config_version DESC LIMIT 1", id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object create(Actor actor, PlantInput.Cultivar input) {
        long id = store.insert("INSERT INTO cultivar(name,description,pest_notes,created_by) VALUES (?,?,?,?)",
                input.name().strip(), text(input.description()), text(input.pestNotes()), actor.id());
        audit.event(actor.id(), "CREATE_CULTIVAR", "CULTIVAR", id, null, id, Map.of());
        return detail(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object edit(Actor actor, long id, PlantInput.Cultivar input) {
        var row = lock(id);
        Problem.version(input.expectedVersion(), Store.number(row.get("row_version")));
        store.update("UPDATE cultivar SET name=?,description=?,pest_notes=?,row_version=row_version+1 WHERE id=?",
                input.name().strip(), text(input.description()), text(input.pestNotes()), id);
        audit.event(actor.id(), "UPDATE_CULTIVAR", "CULTIVAR", id, null, id, Map.of());
        return detail(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object status(Actor actor, long id, PlantInput.Status input, String key) {
        var row = lock(id);
        return audit.once(actor, "CHANGE_CULTIVAR_STATUS", "CULTIVAR", id, null, key, input, () -> {
            Problem.version(input.expectedVersion(), Store.number(row.get("row_version")));
            if (input.enabled() && current(id) == null) throw Problem.conflict("请先填写六项基础范围再启用品种");
            if (!input.enabled() && store.count("SELECT COUNT(*) FROM planting_batch WHERE cultivar_id=? AND batch_status='ACTIVE'", id) > 0) {
                throw Problem.conflict("品种仍有在种批次，请先归档或终止");
            }
            store.update("UPDATE cultivar SET enabled=?,row_version=row_version+1 WHERE id=?", input.enabled(), id);
            return detail(id);
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object saveThresholds(Actor actor, long id, PlantInput.Thresholds input, String key) {
        lock(id);
        return audit.once(actor, "PUBLISH_THRESHOLDS", "CULTIVAR", id, null, key, input, () -> {
            var current = current(id);
            long version = current == null ? 0 : Store.number(current.get("config_version"));
            if (input.expectedVersion() != version) {
                throw new Problem(409, "CONFIG_CHANGED", "阈值已更新，请刷新后重新确认", Map.of("thresholdVersion", version));
            }
            if (!input.baseRanges().isObject() || !input.stageOverrides().isObject()) throw Problem.invalid("阈值配置格式错误");
            input.baseRanges().fieldNames().forEachRemaining(Metric::read);
            input.stageOverrides().fieldNames().forEachRemaining(Stage::read);
            ObjectNode base = JsonNodeFactory.instance.objectNode();
            ObjectNode overrides = JsonNodeFactory.instance.objectNode();
            ObjectNode effective = JsonNodeFactory.instance.objectNode();
            JsonNode oldBase = store.decode(current == null ? null : current.get("base_ranges"));
            JsonNode oldEffective = store.decode(current == null ? null : current.get("effective_ranges"));
            for (var metric : Metric.values()) base.set(metric.name(), metric.range(input.baseRanges().path(metric.name()), oldBase.path(metric.name()), "BASE"));
            for (var stage : Stage.values()) {
                JsonNode incoming = input.stageOverrides().path(stage.name());
                if (!incoming.isMissingNode() && !incoming.isObject()) throw Problem.invalid("阶段覆盖配置格式错误");
                incoming.fieldNames().forEachRemaining(Metric::read);
                ObjectNode activeStage = effective.putObject(stage.name());
                for (var metric : Metric.values()) {
                    boolean override = incoming.has(metric.name());
                    var range = metric.range(override ? incoming.path(metric.name()) : base.path(metric.name()),
                            oldEffective.path(stage.name()).path(metric.name()), override ? "STAGE" : "BASE");
                    activeStage.set(metric.name(), range);
                    if (override) {
                        ObjectNode stageOverrides = overrides.has(stage.name()) ? (ObjectNode) overrides.get(stage.name()) : overrides.putObject(stage.name());
                        stageOverrides.set(metric.name(), range);
                    }
                }
            }
            store.update("""
                    INSERT INTO threshold_config(cultivar_id,config_version,base_ranges,stage_overrides,effective_ranges,demo_data,change_note,created_by)
                    VALUES(?,?,?,?,?,?,?,?)
                    """, id, version + 1, store.encode(base), store.encode(overrides), store.encode(effective),
                    current != null && Store.truth(current.get("demo_data")), input.changeNote(), actor.id());
            return thresholds(id);
        });
    }

    Map<String, Object> lock(long id) {
        return store.require("品种", "SELECT * FROM cultivar WHERE id=? FOR UPDATE", id);
    }

    private String text(String input) {
        return input == null ? "" : input.strip();
    }
}
