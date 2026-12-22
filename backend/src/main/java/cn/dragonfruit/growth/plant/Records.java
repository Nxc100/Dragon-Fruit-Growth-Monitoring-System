package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Audit;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

@Service
public class Records {
    public record Farm(@NotNull Long batchId, @NotNull Long stageId, @NotBlank String activityCode,
                       @NotBlank String occurredAt, @NotBlank @Size(max=1000) String description,
                       String quantity, @Size(max=20) String quantityUnit, @Size(max=500) String note) {}
    public record Harvest(@NotNull Long batchId, @NotBlank String occurredAt, @NotBlank String weightKg,
                          @Size(max=40) String qualityGrade, Integer fruitCount, @Size(max=500) String note) {}
    public record VoidRecord(@NotNull Long expectedVersion, @NotBlank @Size(max=500) String reason) {}
    public record FarmEdit(@NotNull Long expectedVersion, @NotBlank @Size(max=1000) String description) {}

    private static final String DETAILS = """
            FROM growth_record g JOIN planting_batch b ON b.id=g.batch_id JOIN plot p ON p.id=b.plot_id
            JOIN batch_stage s ON s.id=g.stage_id JOIN app_user u ON u.id=g.created_by
            LEFT JOIN app_user v ON v.id=g.voided_by WHERE 1=1
            """;
    private static final String PROJECTION = "SELECT g.*, b.batch_code, b.batch_status, p.name AS plot_name, s.stage_code, u.nickname AS operator_name, v.nickname AS voided_by_name ";
    private final Store store;
    private final Audit audit;
    private final PlantAccess access;

    public Records(Store store,Audit audit,PlantAccess access) {
        this.store = store;
        this.audit = audit;
        this.access = access;
    }

    public Page.Result list(Actor actor,Page page,Long plotId,Long batchId,String stageCode,String kind,LocalDate first,LocalDate last,Boolean effectiveOnly) {
        var scope = access.scope(actor);
        var where = new StringBuilder(DETAILS).append(scope.sql());
        var args = new ArrayList<>(Arrays.asList(scope.parameters()));
        if (plotId != null) { where.append(" AND p.id=?"); args.add(plotId); }
        if (batchId != null) { where.append(" AND g.batch_id=?"); args.add(batchId); }
        if (stageCode != null && !stageCode.isBlank()) { where.append(" AND s.stage_code=?"); args.add(Stage.read(stageCode).name()); }
        if (kind != null && !kind.isBlank()) {
            if (!Set.of("FARM","HARVEST","SIMULATED_CONTROL").contains(kind)) throw Problem.invalid("档案类型无效");
            where.append(" AND g.record_kind=?"); args.add(kind);
        }
        var range = GrowthTime.dates(first,last);
        if (range != null) { where.append(" AND g.occurred_at>=? AND g.occurred_at<?"); args.add(range.start()); args.add(range.end()); }
        if (Boolean.TRUE.equals(effectiveOnly)) where.append(" AND g.voided_at IS NULL");
        long total = store.count("SELECT COUNT(*) " + where,args.toArray());
        args.add(page.pageSize()); args.add(page.offset());
        return page.result(store.views(store.rows(PROJECTION+where+" ORDER BY g.occurred_at DESC,g.id DESC LIMIT ? OFFSET ?",args.toArray())),total);
    }

    public Map<String,Object> detail(Actor actor,long id) {
        var link = store.require("生长档案","SELECT batch_id FROM growth_record WHERE id=?",id);
        access.batch(actor,Store.number(link.get("batch_id")));
        return store.view(store.require("生长档案",PROJECTION+DETAILS+" AND g.id=?",id));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object farm(Actor actor,Farm input,String key) {
        var batch = access.lockBatch(actor,input.batchId());
        return audit.once(actor,"CREATE_FARM_RECORD","BATCH",input.batchId(),null,key,input,() -> {
            access.active(batch);
            if (!Set.of("INSPECT","FERTILIZE","PRUNE","BAG","IRRIGATE","SUPPLEMENT_LIGHT","VENTILATE","OTHER").contains(input.activityCode())) {
                throw Problem.invalid("请选择有效农事操作");
            }
            var stage = store.require("生长阶段","SELECT * FROM batch_stage WHERE batch_id=? AND id=?",input.batchId(),input.stageId());
            var time = GrowthTime.utc(input.occurredAt());
            checkTime(stage,time);
            var quantity = input.quantity() == null || input.quantity().isBlank() ? null : number(input.quantity(),false,"用量");
            if ((quantity != null) != (input.quantityUnit()!=null && !input.quantityUnit().isBlank())) throw Problem.invalid("用量和单位须同时填写");
            long id = store.insert("""
                    INSERT INTO growth_record(batch_id,stage_id,record_kind,activity_code,occurred_at,description,quantity,quantity_unit,note,created_by)
                    VALUES(?,?,'FARM',?,?,?,?,?,?,?)
                    """,input.batchId(),input.stageId(),input.activityCode(),time,input.description().strip(),quantity,
                    quantity == null ? null : input.quantityUnit().strip(),input.note(),actor.id());
            return detail(actor,id);
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object harvest(Actor actor,Harvest input,String key) {
        var batch = access.lockBatch(actor,input.batchId());
        return audit.once(actor,"CREATE_HARVEST","BATCH",input.batchId(),null,key,input,() -> {
            access.active(batch);
            var stage = access.stage(input.batchId());
            if (!"HARVEST".equals(stage.get("stage_code"))) throw Problem.conflict("进入采收期后才能登记产量");
            var time = GrowthTime.utc(input.occurredAt());
            checkTime(stage,time);
            if (input.fruitCount()!=null && input.fruitCount()<0) throw Problem.invalid("果数不能小于零");
            long id=store.insert("""
                    INSERT INTO growth_record(batch_id,stage_id,record_kind,activity_code,occurred_at,description,weight_kg,quality_grade,fruit_count,note,created_by)
                    VALUES(?,?,'HARVEST','HARVEST',?,'采收登记',?,?,?,?,?)
                    """,input.batchId(),stage.get("id"),time,number(input.weightKg(),true,"采收重量"),input.qualityGrade(),input.fruitCount(),input.note(),actor.id());
            return detail(actor,id);
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object editFarm(Actor actor, long id, FarmEdit input, String key) {
        long batchId = Store.number(store.require("生长档案","SELECT batch_id FROM growth_record WHERE id=?",id).get("batch_id"));
        var batch = access.lockBatch(actor,batchId);
        var row = store.require("生长档案","SELECT * FROM growth_record WHERE id=? FOR UPDATE",id);
        if (!actor.admin() && Store.number(row.get("created_by")) != actor.id()) throw Problem.missing("生长档案");
        return audit.once(actor,"EDIT_FARM_RECORD","GROWTH_RECORD",id,null,key,input,() -> {
            access.active(batch);
            Problem.version(input.expectedVersion(), Store.number(row.get("row_version")));
            if (!"FARM".equals(row.get("record_kind")) || row.get("voided_at") != null || row.get("alert_id") != null) {
                throw Problem.conflict("仅可编辑独立且有效的农事记录");
            }
            store.update("UPDATE growth_record SET description=?,row_version=row_version+1 WHERE id=?", input.description().strip(), id);
            audit.event(actor.id(),"UPDATE_FARM_RECORD","GROWTH_RECORD",id,null,id,Map.of("previousDescription",row.get("description")));
            return detail(actor,id);
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Object voidRecord(Actor actor,long id,VoidRecord input,String key) {
        var batchId = Store.number(store.require("生长档案","SELECT batch_id FROM growth_record WHERE id=?",id).get("batch_id"));
        var batch = access.lockBatch(actor,batchId);
        var row = store.require("生长档案","SELECT * FROM growth_record WHERE id=? FOR UPDATE",id);
        if (!actor.admin() && Store.number(row.get("created_by"))!=actor.id()) throw Problem.missing("生长档案");
        return audit.once(actor,"VOID_GROWTH_RECORD","GROWTH_RECORD",id,null,key,input,() -> {
            access.active(batch);
            Problem.version(input.expectedVersion(),Store.number(row.get("row_version")));
            if (row.get("alert_id")!=null || row.get("voided_at")!=null) throw Problem.conflict("处置依据或已作废的记录不能作废");
            store.update("UPDATE growth_record SET voided_at=?,voided_by=?,void_reason=?,row_version=row_version+1 WHERE id=?",
                    GrowthTime.now(),actor.id(),input.reason().strip(),id);
            return detail(actor,id);
        });
    }

    private void checkTime(Map<String,Object> stage,LocalDateTime value) {
        var start = Store.time(stage.get("started_at"));
        var next = store.first("SELECT started_at FROM batch_stage WHERE batch_id=? AND started_at>? ORDER BY started_at LIMIT 1",stage.get("batch_id"),start);
        if (value.isBefore(start) || value.isAfter(GrowthTime.now()) || (next != null && !value.isBefore(Store.time(next.get("started_at"))))) {
            throw Problem.invalid("操作时间须处于所选生长阶段，且不能晚于当前时间");
        }
    }

    private BigDecimal number(String value,boolean positive,String label) {
        if (!value.matches("[0-9]{1,10}(\\.[0-9]{1,2})?")) throw Problem.invalid(label+"须为最多两位小数的有效数值");
        var decimal = new BigDecimal(value);
        if (positive && decimal.signum()<=0) throw Problem.invalid(label+"必须大于零");
        return decimal;
    }
}
