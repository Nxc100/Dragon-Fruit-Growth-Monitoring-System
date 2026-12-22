package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class PlantAccess {
    private final Store store;

    public PlantAccess(Store store) {
        this.store = store;
    }

    public Scope scope(Actor actor) {
        return actor.admin() ? new Scope("", new Object[0]) : new Scope(" AND p.owner_id=?", new Object[]{actor.id()});
    }

    public Map<String, Object> batch(Actor actor, long id) {
        var row = store.require("种植批次", """
                SELECT b.*, p.owner_id, p.name AS plot_name, p.plot_code, c.name AS cultivar_name
                FROM planting_batch b JOIN plot p ON p.id=b.plot_id JOIN cultivar c ON c.id=b.cultivar_id WHERE b.id=?
                """, id);
        own(actor, row.get("owner_id"), "种植批次");
        return row;
    }

    public Map<String, Object> lockBatch(Actor actor, long id) {
        var hint = batch(actor, id);
        store.require("品种", "SELECT id FROM cultivar WHERE id=? FOR UPDATE", hint.get("cultivar_id"));
        var plot = store.require("地块", "SELECT id,owner_id FROM plot WHERE id=? FOR UPDATE", hint.get("plot_id"));
        own(actor, plot.get("owner_id"), "种植批次");
        var result = store.require("种植批次", "SELECT * FROM planting_batch WHERE id=? FOR UPDATE", id);
        result.put("owner_id", plot.get("owner_id"));
        return result;
    }

    public Map<String, Object> stage(long batchId) {
        return store.require("生长阶段", "SELECT * FROM batch_stage WHERE batch_id=? ORDER BY started_at DESC LIMIT 1", batchId);
    }

    public void active(Map<String, Object> batch) {
        if (!"ACTIVE".equals(batch.get("batch_status"))) throw Problem.conflict("批次已结束，只能查看档案");
    }

    public void own(Actor actor, Object ownerId, String subject) {
        if (!actor.admin() && Store.number(ownerId) != actor.id()) throw Problem.missing(subject);
    }

    public record Scope(String sql, Object[] parameters) {}
}
