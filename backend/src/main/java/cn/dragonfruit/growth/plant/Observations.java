package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Audit;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class Observations {
    private final Store store;
    private final Audit audit;
    private final PlantAccess access;
    private final Cultivars cultivars;

    public Observations(Store store, Audit audit, PlantAccess access, Cultivars cultivars) {
        this.store = store;
        this.audit = audit;
        this.access = access;
        this.cultivars = cultivars;
    }

    public Object history(Actor actor, long batchId, Page page, LocalDate startDate, LocalDate endDate, String source, String state) {
        access.batch(actor,batchId);
        var where = new StringBuilder(" FROM observation o JOIN batch_stage s ON s.id=o.stage_id WHERE o.batch_id=?");
        var args = new ArrayList<>();
        args.add(batchId);
        var dates = GrowthTime.dates(startDate, endDate);
        if (dates != null) { where.append(" AND o.observed_at>=? AND o.observed_at<?"); args.add(dates.start()); args.add(dates.end()); }
        if (source != null && !source.isBlank()) {
            if (!Set.of("MANUAL", "DEMO").contains(source)) throw Problem.invalid("观测来源无效");
            where.append(" AND o.observation_source=?"); args.add(source);
        }
        if (state != null && !state.isBlank()) {
            if (!Set.of("VALID", "SUPERSEDED").contains(state)) throw Problem.invalid("观测状态无效");
            where.append(" AND o.observation_status=?"); args.add(state);
        }
        long total = store.count("SELECT COUNT(*)" + where, args.toArray());
        args.add(page.pageSize()); args.add(page.offset());
        return page.result(store.views(store.rows("SELECT o.*,s.stage_code" + where + " ORDER BY o.observed_at DESC,o.id DESC LIMIT ? OFFSET ?", args.toArray())), total);
    }

    public Map<String, Object> detail(Actor actor, long id) {
        var row = observation(id);
        access.batch(actor, Store.number(row.get("batch_id")));
        return view(id, row);
    }

    public Object latest(Actor actor, long batchId) {
        access.batch(actor,batchId);
        var row = latestRow(batchId, Store.number(access.stage(batchId).get("id")));
        return row == null ? null : view(Store.number(row.get("id")), row);
    }

    public Object context(Actor actor, long batchId) {
        var batch = access.batch(actor,batchId);
        access.active(batch);
        var stage = access.stage(batchId);
        var configuration = config(batch);
        String stageCode = stage.get("stage_code").toString();
        var snapshot = store.decode(configuration.get("effective_ranges")).path(stageCode);
        var normal = JsonNodeFactory.instance.objectNode();
        var abnormal = JsonNodeFactory.instance.objectNode();
        for (var metric : Metric.values()) {
            var bounds = snapshot.path(metric.name());
            BigDecimal mid = Metric.decimal(bounds.path("lower")).add(Metric.decimal(bounds.path("upper"))).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
            normal.put(metric.name(), mid.toPlainString());
            abnormal.put(metric.name(), mid.toPlainString());
        }
        boolean possible = false;
        for (var metric : List.of(Metric.SOIL_MOISTURE,Metric.LIGHT_INTENSITY,Metric.AIR_TEMPERATURE,Metric.AIR_HUMIDITY,Metric.SOIL_TEMPERATURE,Metric.SOIL_PH)) {
            BigDecimal out = metric.outside(snapshot.path(metric.name()));
            if (out != null) { abnormal.put(metric.name(), out.toPlainString()); possible = true; break; }
        }
        return Map.of("stageRecordId", stage.get("id").toString(), "stageCode", stageCode,
                "thresholdVersion", configuration.get("config_version"), "ranges", snapshot, "normalSample", normal,
                "abnormalSample", possible ? abnormal : JsonNodeFactory.instance.nullNode());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object create(Actor actor, long batchId, PlantInput.Sample input, String key) {
        var batch = access.lockBatch(actor,batchId);
        return audit.once(actor, "RECORD_OBSERVATION", "BATCH", batchId, null, key, input, () -> {
            access.active(batch);
            var stage = access.stage(batchId);
            var configuration = config(batch);
            long stageId = Store.number(stage.get("id"));
            long version = Store.number(configuration.get("config_version"));
            if (input.stageRecordId() != stageId || input.thresholdVersion() != version) {
                throw new Problem(409,"CONFIG_CHANGED","阶段或阈值已更新，请核对后重试",Map.of("stageRecordId", Long.toString(stageId), "thresholdVersion",version));
            }
            if (!Set.of("MANUAL", "DEMO").contains(input.source())) throw Problem.invalid("观测来源无效");
            long sample = store.count("SELECT COALESCE(MAX(sample_no),0)+1 FROM observation WHERE batch_id=?",batchId);
            var snapshot = store.decode(configuration.get("effective_ranges")).path(stage.get("stage_code").toString());
            return save(actor, batchId, stageId, Store.number(batch.get("cultivar_id")), version, sample, 1, null,
                    input.source(), GrowthTime.now(), snapshot, input.measurements(), input.note(), null, Store.number(batch.get("owner_id")));
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object correct(Actor actor, long id, PlantInput.Correction input, String key) {
        var reference = observation(id);
        long batchId = Store.number(reference.get("batch_id"));
        var batch = access.lockBatch(actor,batchId);
        return audit.once(actor,"CORRECT_OBSERVATION","OBSERVATION",id,null,key,input,() -> {
            access.active(batch);
            long stageId = Store.number(access.stage(batchId).get("id"));
            var original = latestRow(batchId,stageId);
            if (original == null || Store.number(original.get("id")) != id) throw Problem.conflict("只能更正该批次当前阶段最新有效观测");
            if (store.count("SELECT COUNT(*) FROM alert WHERE close_observation_id=?",id)>0) throw Problem.conflict("该观测已作为结案证据，只能新增观测");
            var snapshot = store.decode(original.get("threshold_snapshot"));
            store.update("UPDATE observation SET observation_status='SUPERSEDED' WHERE id=?",id);
            return save(actor, batchId, stageId, Store.number(original.get("cultivar_id")), Store.number(original.get("config_version")),
                    Store.number(original.get("sample_no")), Store.number(original.get("revision_no"))+1, id,
                    original.get("observation_source").toString(),Store.time(original.get("observed_at")), snapshot,
                    input.measurements(),input.note(),input.correctionReason().strip(),Store.number(batch.get("owner_id")));
        });
    }

    Map<String, Object> observation(long id) {
        return store.require("观测", "SELECT o.*,s.stage_code FROM observation o JOIN batch_stage s ON s.id=o.stage_id WHERE o.id=?",id);
    }

    Map<String, Object> latestRow(long batchId, long stageId) {
        return store.first("""
                SELECT o.*, s.stage_code FROM observation o JOIN batch_stage s ON s.id=o.stage_id
                WHERE o.batch_id=? AND o.stage_id=? AND o.observation_status='VALID' ORDER BY o.sample_no DESC LIMIT 1
                """,batchId,stageId);
    }

    private Map<String,Object> config(Map<String,Object> batch) {
        var config = cultivars.current(Store.number(batch.get("cultivar_id")));
        if (config == null) throw Problem.conflict("该品种尚未配置阈值");
        return config;
    }

    private Map<String, Object> save(Actor actor, long batch, long stage, long cultivar, long version, long sample,
                                      long revision, Long replaces, String source, LocalDateTime observed, JsonNode snapshot,
                                      JsonNode measurements, String note, String reason, long owner) {
        var values = Metric.values(measurements);
        var judgments = JsonNodeFactory.instance.objectNode();
        for (var metric : Metric.values()) judgments.put(metric.name(), metric.judge(values.get(metric),snapshot.path(metric.name())));
        long id = store.insert("""
                INSERT INTO observation(batch_id,stage_id,cultivar_id,config_version,sample_no,revision_no,replaces_observation_id,
                    observation_source,observed_at,air_temperature,air_humidity,soil_temperature,soil_moisture,light_intensity,soil_ph,
                    threshold_snapshot,judgments,note,correction_reason,created_by,created_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,batch,stage,cultivar,version,sample,revision,replaces,source,observed,
                values.get(Metric.AIR_TEMPERATURE),values.get(Metric.AIR_HUMIDITY),values.get(Metric.SOIL_TEMPERATURE),values.get(Metric.SOIL_MOISTURE),
                values.get(Metric.LIGHT_INTENSITY),values.get(Metric.SOIL_PH),store.encode(snapshot),store.encode(judgments),note,reason,actor.id(),GrowthTime.now());
        updateAlerts(batch,stage,id,judgments,owner);
        return view(id,observation(id));
    }

    private void updateAlerts(long batch,long stage,long observationId,JsonNode judgments,long owner) {
        for (var metric : Metric.values()) {
            var open = store.first("SELECT id FROM alert WHERE batch_id=? AND open_metric_key=? FOR UPDATE",batch,metric.name());
            if (open != null) {
                store.update("UPDATE alert SET latest_observation_id=?,row_version=row_version+1 WHERE id=?",observationId,open.get("id"));
                continue;
            }
            String result = judgments.path(metric.name()).asText();
            if ("NORMAL".equals(result)) continue;
            long alertId = store.insert("""
                    INSERT INTO alert(batch_id,stage_id,metric_code,assignee_id,first_observation_id,latest_observation_id,triggered_at)
                    VALUES(?,?,?,?,?,?,?)
                    """,batch,stage,metric.name(),owner,observationId,observationId,GrowthTime.now());
            String title = metric.label + ("LOW".equals(result) ? "偏低" : "偏高");
            store.insert("""
                    INSERT INTO in_app_message(alert_id,recipient_id,delivery_no,message_type,title,content)
                    VALUES(?,?,1,'ALERT_TRIGGERED',?,?)
                    """,alertId,owner,title,title+"，请打开预警详情核查并记录措施。");
            audit.event(null,"ALERT_TRIGGERED","ALERT",alertId,alertId,observationId,Map.of("metric",metric.name(),"recipientId",owner));
        }
    }

    private Map<String,Object> view(long id, Map<String,Object> row) {
        var view = store.view(row);
        view.put("alerts",store.views(store.rows("SELECT id,metric_code,alert_status FROM alert WHERE first_observation_id=? OR (latest_observation_id=? AND alert_status<>'CLOSED') ORDER BY id",id,id)));
        var replacement = store.first("SELECT id FROM observation WHERE replaces_observation_id=?",id);
        view.put("replacementId",replacement == null ? null : replacement.get("id").toString());
        view.put("protectedEvidence",store.count("SELECT COUNT(*) FROM alert WHERE close_observation_id=?",id)>0);
        return view;
    }
}
