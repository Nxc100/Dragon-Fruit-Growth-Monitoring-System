package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Audit;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class Batches {
    private static final String BATCH_ROWS = """
            FROM planting_batch b JOIN plot p ON p.id=b.plot_id JOIN cultivar c ON c.id=b.cultivar_id
            JOIN batch_stage s ON s.id=(SELECT bs.id FROM batch_stage bs WHERE bs.batch_id=b.id ORDER BY bs.started_at DESC LIMIT 1)
            WHERE 1=1
            """;
    private final Store store;
    private final Audit audit;
    private final PlantAccess access;
    private final Cultivars cultivars;

    public Batches(Store store, Audit audit, PlantAccess access, Cultivars cultivars) {
        this.store = store;
        this.audit = audit;
        this.access = access;
        this.cultivars = cultivars;
    }

    public Object list(Actor actor, Page page, Long plotId, Long cultivarId, String status, java.time.LocalDate startDate, java.time.LocalDate endDate) {
        var scope = access.scope(actor);
        var where = new StringBuilder(BATCH_ROWS).append(scope.sql());
        var args = new ArrayList<>(Arrays.asList(scope.parameters()));
        if (plotId != null) { where.append(" AND b.plot_id=?"); args.add(plotId); }
        if (cultivarId != null) { where.append(" AND b.cultivar_id=?"); args.add(cultivarId); }
        if (startDate != null || endDate != null) { GrowthTime.dates(startDate, endDate); where.append(" AND b.planting_date BETWEEN ? AND ?"); args.add(startDate); args.add(endDate); }
        if (status != null && !status.isBlank()) {
            if (!Set.of("ACTIVE", "ARCHIVED", "TERMINATED").contains(status)) throw Problem.invalid("批次状态无效");
            where.append(" AND b.batch_status=?"); args.add(status);
        }
        long total = store.count("SELECT COUNT(*) " + where, args.toArray());
        args.add(page.pageSize()); args.add(page.offset());
        return page.result(store.views(store.rows("SELECT b.*,p.name AS plot_name,p.plot_code,c.name AS cultivar_name,s.id AS stage_record_id,s.stage_code "
                + where + " ORDER BY b.created_at DESC,b.id DESC LIMIT ? OFFSET ?", args.toArray())), total);
    }

    public Map<String, Object> detail(Actor actor, long id) {
        var result = store.view(access.batch(actor, id));
        result.put("stage", store.view(access.stage(id)));
        result.put("stages", store.views(store.rows("SELECT s.*,u.nickname AS operator_name FROM batch_stage s JOIN app_user u ON u.id=s.created_by WHERE s.batch_id=? ORDER BY s.started_at", id)));
        result.put("activeAlertCount", activeAlerts(id));
        result.put("validHarvestCount", store.count("SELECT COUNT(*) FROM v_valid_harvest WHERE batch_id=?", id));
        result.put("harvestKg", store.first("SELECT COALESCE(SUM(weight_kg),0.00) AS total FROM v_valid_harvest WHERE batch_id=?", id).get("total").toString());
        return result;
    }

    public Object timeline(Actor actor, long id, Page page, String kind, String stage, LocalDate startDate, LocalDate endDate) {
        access.batch(actor, id);
        var clauses = new StringBuilder("""
                 FROM (
                   SELECT s.id, s.stage_code, s.started_at AS event_at, 'STAGE' AS event_kind, NULL AS metric_code,
                          NULL AS alert_status, COALESCE(s.change_note,'阶段变更') AS description, u.nickname AS actor_name
                   FROM batch_stage s JOIN app_user u ON u.id=s.created_by WHERE s.batch_id=?
                   UNION ALL
                   SELECT g.id,s.stage_code,g.occurred_at,g.record_kind,NULL,NULL,
                          IF(g.voided_at IS NULL,g.description,CONCAT('已作废 · ',g.description)),u.nickname
                   FROM growth_record g JOIN batch_stage s ON s.id=g.stage_id JOIN app_user u ON u.id=g.created_by WHERE g.batch_id=?
                   UNION ALL
                   SELECT a.id,s.stage_code,a.triggered_at,'ALERT',a.metric_code,a.alert_status,
                          '环境指标越界',u.nickname
                   FROM alert a JOIN batch_stage s ON s.id=a.stage_id JOIN app_user u ON u.id=a.assignee_id WHERE a.batch_id=?
                 ) t WHERE 1=1
                """);
        var args = new ArrayList<Object>(List.of(id, id, id));
        if (kind != null && !kind.isBlank()) {
            if (!Set.of("STAGE", "FARM", "HARVEST", "SIMULATED_CONTROL", "ALERT").contains(kind)) throw Problem.invalid("档案事项类型无效");
            clauses.append(" AND event_kind=?"); args.add(kind);
        }
        if (stage != null && !stage.isBlank()) { clauses.append(" AND stage_code=?"); args.add(Stage.read(stage).name()); }
        var range = GrowthTime.dates(startDate, endDate);
        if (range != null) { clauses.append(" AND event_at>=? AND event_at<?"); args.add(range.start()); args.add(range.end()); }
        long total = store.count("SELECT COUNT(*)" + clauses, args.toArray());
        args.add(page.pageSize()); args.add(page.offset());
        return page.result(store.views(store.rows("SELECT t.*" + clauses + " ORDER BY event_at DESC,event_kind,id DESC LIMIT ? OFFSET ?", args.toArray())), total);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object create(Actor actor, PlantInput.OpenBatch input, String key) {
        var hint = store.require("地块", "SELECT owner_id FROM plot WHERE id=?", input.plotId());
        var owner = store.require("种植技术员", "SELECT id,role_code,enabled FROM app_user WHERE id=? FOR UPDATE", hint.get("owner_id"));
        var cultivar = cultivars.lock(input.cultivarId());
        var plot = store.require("地块", "SELECT * FROM plot WHERE id=? FOR UPDATE", input.plotId());
        return audit.once(actor, "OPEN_BATCH", "PLOT", input.plotId(), null, key, input, () -> {
            if (!Store.truth(plot.get("enabled")) || !Store.truth(cultivar.get("enabled")) || cultivars.current(input.cultivarId()) == null) {
                throw Problem.conflict("请选择启用的地块和已配置阈值的品种");
            }
            if (!owner.get("id").equals(plot.get("owner_id")) || !"TECHNICIAN".equals(owner.get("role_code")) || !Store.truth(owner.get("enabled"))) {
                throw Problem.conflict("请先确认该地块的负责人有效");
            }
            if (store.count("SELECT COUNT(*) FROM planting_batch WHERE active_plot_key=?", input.plotId()) > 0) {
                throw Problem.conflict("地块已有在种批次，请先归档或终止");
            }
            if (!input.batchCode().matches("[A-Za-z0-9_-]{1,40}")) throw Problem.invalid("批次编号限字母、数字、短横线或下划线");
            if (input.plantingDate().isAfter(GrowthTime.today())) throw Problem.invalid("种植日期不能晚于今天");
            var initial = Stage.read(input.initialStage());
            var planted = GrowthTime.start(input.plantingDate());
            var started = initial == Stage.SEEDLING ? planted : GrowthTime.utc(input.stageStartedAt());
            if (started.isBefore(planted) || started.isAfter(GrowthTime.now())) throw Problem.invalid("阶段开始时间须在种植日期与当前时刻之间");
            long id = store.insert("INSERT INTO planting_batch(batch_code,plot_id,cultivar_id,planting_date,note,created_by) VALUES (?,?,?,?,?,?)",
                    input.batchCode(), input.plotId(), input.cultivarId(), input.plantingDate(), input.note(), actor.id());
            store.insert("INSERT INTO batch_stage(batch_id,stage_code,started_at,created_by,change_note) VALUES(?,?,?,?,'初始建档')", id, initial.name(), started, actor.id());
            return detail(actor, id);
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object edit(Actor actor, long id, PlantInput.BatchEdit input) {
        var batch = access.lockBatch(actor, id);
        access.active(batch);
        Problem.version(input.expectedVersion(), Store.number(batch.get("row_version")));
        store.update("UPDATE planting_batch SET note=?,public_summary=?,row_version=row_version+1 WHERE id=?", input.note(), input.publicSummary(), id);
        audit.event(actor.id(), "EDIT_BATCH", "BATCH", id, null, id, Map.of());
        return detail(actor, id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object action(Actor actor, long id, String operation, PlantInput.BatchAction input, String key) {
        var batch = access.lockBatch(actor, id);
        if (!Set.of("advance-stage", "archive", "terminate", "publish", "unpublish").contains(operation)) throw Problem.missing("操作");
        return audit.once(actor, operation.replace('-', '_').toUpperCase(java.util.Locale.ROOT), "BATCH", id, null, key, input, () -> {
            access.active(batch);
            Problem.version(input.expectedVersion(), Store.number(batch.get("row_version")));
            switch (operation) {
                case "advance-stage" -> advance(actor, id, input.reason());
                case "archive" -> archive(actor, id);
                case "terminate" -> end(actor, id, "TERMINATED", requiredReason(input.reason()));
                case "publish", "unpublish" -> publish(actor, id, operation.equals("publish"));
                default -> throw Problem.missing("操作");
            }
            return detail(actor, id);
        });
    }

    private void advance(Actor actor, long id, String reason) {
        var stage = access.stage(id);
        int position = Stage.read(stage.get("stage_code").toString()).ordinal();
        if (position == Stage.values().length - 1) throw Problem.conflict("已进入采收期，可登记采收或结束批次");
        if (activeAlerts(id) > 0) throw Problem.conflict("仍有未结预警，请先处理");
        var started = GrowthTime.now();
        if (!started.isAfter(Store.time(stage.get("started_at")))) throw Problem.conflict("阶段刚刚更新，请刷新后重试");
        store.insert("INSERT INTO batch_stage(batch_id,stage_code,started_at,created_by,change_note) VALUES(?,?,?,?,?)",
                id, Stage.values()[position + 1].name(), started, actor.id(), requiredReason(reason));
        store.update("UPDATE planting_batch SET row_version=row_version+1 WHERE id=?", id);
    }

    private void archive(Actor actor, long id) {
        if (!"HARVEST".equals(access.stage(id).get("stage_code"))) throw Problem.conflict("进入采收期才可归档");
        if (activeAlerts(id) > 0) throw Problem.conflict("请先关闭该批次的所有预警");
        if (store.count("SELECT COUNT(*) FROM v_valid_harvest WHERE batch_id=?", id) == 0) throw Problem.conflict("请先登记有效采收");
        end(actor, id, "ARCHIVED", null);
    }

    private void end(Actor actor, long id, String target, String reason) {
        var now = GrowthTime.now();
        if (target.equals("TERMINATED")) {
            var active = store.rows("SELECT id FROM alert WHERE batch_id=? AND alert_status<>'CLOSED' ORDER BY id FOR UPDATE", id);
            for (var alert : active) {
                long alertId = Store.number(alert.get("id"));
                store.update("""
                        UPDATE alert SET alert_status='CLOSED',close_reason='BATCH_TERMINATED',close_conclusion=?,closed_at=?,closed_by=?,row_version=row_version+1
                        WHERE id=?
                        """, reason, now, actor.id(), alertId);
                audit.event(actor.id(), "CLOSE_ALERT", "ALERT", alertId, alertId, null, Map.of("reason", "BATCH_TERMINATED", "conclusion", reason));
            }
        }
        store.update("""
                UPDATE planting_batch SET batch_status=?, ended_at=?, ended_by=?, end_reason=?, is_published=0,
                published_at=NULL,published_by=NULL,row_version=row_version+1 WHERE id=?
                """, target, now, actor.id(), reason, id);
    }

    private void publish(Actor actor, long id, boolean visible) {
        store.update("UPDATE planting_batch SET is_published=?,published_at=?,published_by=?,row_version=row_version+1 WHERE id=?",
                visible, visible ? GrowthTime.now() : null, visible ? actor.id() : null, id);
    }

    private long activeAlerts(long batchId) {
        return store.count("SELECT COUNT(*) FROM alert WHERE batch_id=? AND alert_status<>'CLOSED'", batchId);
    }

    private String requiredReason(String reason) {
        if (reason == null || reason.isBlank()) throw Problem.invalid("请填写变更说明");
        return reason.strip();
    }
}
