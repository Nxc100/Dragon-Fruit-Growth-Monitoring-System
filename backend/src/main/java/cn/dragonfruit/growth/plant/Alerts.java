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
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class Alerts {
    private static final String JOINED = """
            FROM alert a JOIN planting_batch b ON b.id=a.batch_id JOIN plot p ON p.id=b.plot_id
              JOIN app_user u ON u.id=a.assignee_id JOIN batch_stage s ON s.id=a.stage_id
            WHERE 1=1
            """;
    private final Store store;
    private final Audit audit;
    private final PlantAccess access;
    private final Observations observations;
    private final Cultivars cultivars;

    public Alerts(Store store, Audit audit, PlantAccess access, Observations observations, Cultivars cultivars) {
        this.store = store;
        this.audit = audit;
        this.access = access;
        this.observations = observations;
        this.cultivars = cultivars;
    }

    public Page.Result list(Actor actor, Page page, Long plotId, Long batchId, Long assigneeId, String stageCode, String metricCode,
                       String status, LocalDate startDate, LocalDate endDate, String dateBasis) {
        var scope = access.scope(actor);
        var where = new StringBuilder(JOINED).append(scope.sql());
        var args = new ArrayList<>(Arrays.asList(scope.parameters()));
        if (plotId != null) { where.append(" AND p.id=?"); args.add(plotId); }
        if (batchId != null) { where.append(" AND b.id=?"); args.add(batchId); }
        if (assigneeId != null) { where.append(" AND a.assignee_id=?"); args.add(assigneeId); }
        if (stageCode != null && !stageCode.isBlank()) { where.append(" AND s.stage_code=?"); args.add(Stage.read(stageCode).name()); }
        if (metricCode != null && !metricCode.isBlank()) { where.append(" AND a.metric_code=?"); args.add(Metric.read(metricCode).name()); }
        if (status != null && !status.isBlank()) {
            if ("OPEN".equals(status)) where.append(" AND a.alert_status<>'CLOSED'");
            else {
                if (!Set.of("PENDING","PROCESSING","WAITING_RETEST","CLOSED").contains(status)) throw Problem.invalid("预警状态无效");
                where.append(" AND a.alert_status=?"); args.add(status);
            }
        }
        var dates = GrowthTime.dates(startDate,endDate);
        if (dates != null) {
            String column = "CLOSED".equals(dateBasis) ? "a.closed_at" : "a.triggered_at";
            where.append(" AND ").append(column).append(">=? AND ").append(column).append("<?");
            args.add(dates.start()); args.add(dates.end());
        }
        long total = store.count("SELECT COUNT(*) " + where,args.toArray());
        args.add(page.pageSize()); args.add(page.offset());
        return page.result(store.views(store.rows("SELECT a.*,p.name AS plot_name,b.batch_code,s.stage_code,u.nickname AS assignee_name "
                +where+" ORDER BY a.triggered_at DESC,a.id DESC LIMIT ? OFFSET ?",args.toArray())),total);
    }

    public Map<String,Object> detail(Actor actor,long id) {
        var row = store.require("预警", "SELECT a.*,p.name AS plot_name,b.batch_code,s.stage_code,u.nickname AS assignee_name " + JOINED + " AND a.id=?",id);
        var batch = access.batch(actor,Store.number(row.get("batch_id")));
        var result = store.view(row);
        result.put("firstObservation", observations.detail(actor,Store.number(row.get("first_observation_id"))));
        result.put("latestObservation", observations.detail(actor,Store.number(row.get("latest_observation_id"))));
        result.put("closeObservation", row.get("close_observation_id") == null ? null : observations.detail(actor,Store.number(row.get("close_observation_id"))));
        result.put("timeline", store.views(store.rows("""
                SELECT l.action_code,l.detail,l.acted_at,l.result_id,u.nickname AS actor_name
                FROM operation_log l LEFT JOIN app_user u ON u.id=l.actor_id
                WHERE l.alert_id=? AND l.idempotency_key IS NULL ORDER BY l.acted_at,l.id
                """,id)));
        result.put("actions", actions(row,batch));
        return result;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object act(Actor actor,long id,String action,PlantInput.AlertAction input,String key) {
        if (!Set.of("start","simulate-action","submit-treatment","resume","close").contains(action)) throw Problem.missing("操作");
        var hint = store.require("预警","SELECT batch_id FROM alert WHERE id=?",id);
        long batchId = Store.number(hint.get("batch_id"));
        var batch = access.lockBatch(actor,batchId);
        var alert = store.require("预警","SELECT * FROM alert WHERE id=? FOR UPDATE",id);
        if (Store.number(alert.get("assignee_id")) != actor.id() && !"CLOSED".equals(alert.get("alert_status"))) throw Problem.missing("预警");
        String requestAction = "ALERT_REQUEST_"+action.replace('-','_').toUpperCase(java.util.Locale.ROOT);
        Object requestBody = input;
        if ("simulate-action".equals(action)) {
            requestAction = "SIMULATE_ACTION";
            var fields = new java.util.LinkedHashMap<String,Object>();
            fields.put("actionCode",input.actionCode());
            fields.put("note",input.note());
            requestBody = fields;
        }
        return audit.once(actor,requestAction,"ALERT",id,id,key,requestBody,() -> {
            access.active(batch);
            Problem.version(input.expectedVersion(),Store.number(alert.get("row_version")));
            var state = alert.get("alert_status").toString();
            if ("CLOSED".equals(state)) throw Problem.conflict("该预警已关闭");
            switch (action) {
                case "start" -> {
                    requireState(state,"PENDING");
                    store.update("UPDATE alert SET alert_status='PROCESSING',row_version=row_version+1 WHERE id=?",id);
                    audit.event(actor.id(),"START_ALERT","ALERT",id,id,null,Map.of("status","PROCESSING"));
                }
                case "simulate-action" -> {
                    requireState(state,"PROCESSING");
                    return simulate(actor,id,alert,input);
                }
                case "submit-treatment" -> {
                    requireState(state,"PROCESSING");
                    submit(actor,id,batchId,input);
                }
                case "resume" -> {
                    requireState(state,"WAITING_RETEST");
                    if (!actions(alert,batch).get("canResume")) throw Problem.conflict("请先确认新复测数据；复测仍越界后可继续处理");
                    store.update("UPDATE alert SET alert_status='PROCESSING', row_version=row_version+1 WHERE id=?",id);
                    audit.event(actor.id(),"RESUME_ALERT","ALERT",id,id,null,Map.of("status","PROCESSING"));
                }
                case "close" -> close(actor,id,alert,batch,input);
                default -> throw Problem.missing("操作");
            }
            return detail(actor,id);
        });
    }

    private Object simulate(Actor actor,long id,Map<String,Object> row,PlantInput.AlertAction input) {
        String description = switch (input.actionCode() == null ? "" : input.actionCode()) {
            case "IRRIGATE" -> "模拟灌溉";
            case "SUPPLEMENT_LIGHT" -> "模拟补光";
            case "VENTILATE" -> "模拟通风";
            default -> throw Problem.invalid("请选择有效的模拟动作");
        };
        var occurred = GrowthTime.now();
        long record = store.insert("""
                INSERT INTO growth_record(batch_id,stage_id,alert_id,record_kind,activity_code,occurred_at,description,note,created_by)
                VALUES (?,?,?,'SIMULATED_CONTROL',?,?,?,?,?)
                """,row.get("batch_id"),row.get("stage_id"),id,input.actionCode(),occurred,description+"执行成功",input.note(),actor.id());
        store.update("UPDATE alert SET row_version=row_version+1 WHERE id=?",id);
        audit.event(actor.id(),"SIMULATE_ACTION","ALERT",id,id,record,Map.of("activityCode",input.actionCode(),"simulated",true));
        return Map.of("recordId",Long.toString(record),"simulated",true,"actionCode",input.actionCode(),
                "executedAt", occurred.atOffset(java.time.ZoneOffset.UTC).toString(),"result",description+"已登记");
    }

    private void submit(Actor actor,long id,long batchId,PlantInput.AlertAction input) {
        String measure = required(input.measure(),"请填写处置措施");
        String note = required(input.note(),"请填写处置说明");
        long sample = store.count("SELECT COALESCE(MAX(sample_no),0) FROM observation WHERE batch_id=?",batchId);
        store.update("UPDATE alert SET alert_status='WAITING_RETEST',treatment_sample_no=?,treatment_submitted_at=?,row_version=row_version+1 WHERE id=?",
                sample, GrowthTime.now(),id);
        audit.event(actor.id(),"SUBMIT_TREATMENT","ALERT",id,id,null,Map.of("measure",measure,"note",note,"baselineSampleNo",sample));
    }

    private void close(Actor actor,long id,Map<String,Object> alert,Map<String,Object> batch,PlantInput.AlertAction input) {
        long batchId = Store.number(alert.get("batch_id"));
        long stageId = Store.number(alert.get("stage_id"));
        var current = observations.latestRow(batchId,stageId);
        long latest = current == null ? 0 : Store.number(current.get("id"));
        if (input.evidenceObservationId() == null || input.evidenceObservationId() != latest || latest == 0) {
            throw new Problem(409,"EVIDENCE_CHANGED","观测依据已变化，请刷新后核对",Map.of("evidenceObservationId",Long.toString(latest)));
        }
        var allowed = actions(alert,batch);
        if ("RETEST_PASSED".equals(input.reasonCode()) && !allowed.get("canCloseRetest")) throw Problem.conflict("请使用当前阈值下的新观测完成达标复测");
        if ("INPUT_CORRECTED".equals(input.reasonCode()) && !allowed.get("canCloseCorrection")) throw Problem.conflict("更正记录不满足结案条件");
        if (input.reasonCode() == null || !Set.of("RETEST_PASSED","INPUT_CORRECTED").contains(input.reasonCode())) throw Problem.invalid("请选择有效的结案理由");
        String conclusion = required(input.conclusion(),"请填写结案结论");
        store.update("""
                UPDATE alert SET alert_status='CLOSED',close_reason=?,close_observation_id=?,close_conclusion=?,closed_by=?,closed_at=?,row_version=row_version+1
                WHERE id=?
                """,input.reasonCode(),latest,conclusion,actor.id(),GrowthTime.now(),id);
        audit.event(actor.id(),"CLOSE_ALERT","ALERT",id,id,latest,Map.of("reason",input.reasonCode(),"conclusion",conclusion));
    }

    private Map<String,Boolean> actions(Map<String,Object> alert,Map<String,Object> batch) {
        if ("CLOSED".equals(alert.get("alert_status"))) return Map.of("canResume",false,"canCloseRetest",false,"canCloseCorrection",false);
        long batchId = Store.number(alert.get("batch_id"));
        long stageId = Store.number(alert.get("stage_id"));
        var sample = observations.latestRow(batchId,stageId);
        if (sample == null) return Map.of("canResume",false,"canCloseRetest",false,"canCloseCorrection",false);
        var config = cultivars.current(Store.number(batch.get("cultivar_id")));
        var metric = alert.get("metric_code").toString();
        var snapshot = store.decode(sample.get("threshold_snapshot")).path(metric);
        var newRange = store.decode(config.get("effective_ranges")).path(sample.get("stage_code").toString()).path(metric);
        boolean currentVersion = snapshot.path("ruleVersion").asLong() == newRange.path("ruleVersion").asLong();
        boolean normal = "NORMAL".equals(store.decode(sample.get("judgments")).path(metric).asText());
        boolean fresh = "WAITING_RETEST".equals(alert.get("alert_status")) && alert.get("treatment_sample_no") != null
                && Store.number(sample.get("sample_no")) > Store.number(alert.get("treatment_sample_no"));
        boolean corrected = sample.get("replaces_observation_id") != null && Store.number(sample.get("replaces_observation_id")) == Store.number(alert.get("first_observation_id"));
        return Map.of("canResume",currentVersion && fresh && !normal,"canCloseRetest",currentVersion && fresh && normal,
                "canCloseCorrection",currentVersion && corrected && normal);
    }

    public Object messages(Actor actor,Page page,Boolean unread) {
        String where = messageScope() + (unread == null ? "" : unread ? " AND m.read_at IS NULL" : " AND m.read_at IS NOT NULL");
        long total=store.count("SELECT COUNT(*) "+where,actor.id(),actor.id());
        return page.result(store.views(store.rows("SELECT m.*,p.name AS plot_name,a.metric_code "+where+" ORDER BY m.created_at DESC,m.id DESC LIMIT ? OFFSET ?",
                actor.id(),actor.id(),page.pageSize(),page.offset())),total);
    }

    public Object unread(Actor actor) {
        return Map.of("unread",store.count("SELECT COUNT(*) "+messageScope()+" AND m.read_at IS NULL",actor.id(),actor.id()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object markRead(Actor actor,List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size()>100 || ids.contains(null)) throw Problem.invalid("请选择要标记为已读的消息");
        var args = new ArrayList<>(List.of(GrowthTime.now(),actor.id(),actor.id()));
        args.addAll(ids);
        int changed = store.update("""
                UPDATE in_app_message m JOIN alert a ON a.id=m.alert_id JOIN planting_batch b ON b.id=a.batch_id JOIN plot p ON p.id=b.plot_id
                SET m.read_at=? WHERE m.recipient_id=? AND p.owner_id=? AND m.read_at IS NULL AND m.id IN (
                """+String.join(",",Collections.nCopies(ids.size(),"?"))+")",args.toArray());
        return Map.of("changed",changed);
    }

    private String messageScope() {
        return """
                FROM in_app_message m JOIN alert a ON a.id=m.alert_id JOIN planting_batch b ON b.id=a.batch_id
                JOIN plot p ON p.id=b.plot_id WHERE m.recipient_id=? AND p.owner_id=?
                """;
    }

    private void requireState(String actual,String expected) {
        if (!actual.equals(expected)) throw Problem.conflict("当前预警状态不允许此操作");
    }

    private String required(String value,String message) {
        if (value == null || value.isBlank()) throw Problem.invalid(message);
        return value.strip();
    }
}
