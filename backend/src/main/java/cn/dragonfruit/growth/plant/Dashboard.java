package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Service
public class Dashboard {
    private final Store store;
    private final PlantAccess access;

    public Dashboard(Store store,PlantAccess access) {
        this.store = store;
        this.access = access;
    }

    public Map<String, Object> data(Actor actor,Long plotId,LocalDate startDate,LocalDate endDate) {
        var today = GrowthTime.today();
        if (startDate == null && endDate == null) { startDate=today.minusDays(6); endDate=today; }
        var dates = GrowthTime.dates(startDate,endDate);
        if (dates == null) throw Problem.invalid("请选择有效日期范围");
        var scope = access.scope(actor);
        String filter = scope.sql() + (plotId == null ? "" : " AND p.id=?");
        var args = new ArrayList<>(Arrays.asList(scope.parameters()));
        if (plotId != null) args.add(plotId);
        var rows = store.views(store.rows("""
                SELECT b.id AS batch_id,b.batch_code,p.id AS plot_id,p.name AS plot_name,s.stage_code,c.name AS cultivar_name,
                       o.id AS observation_id,o.observed_at,o.observation_source,o.judgments,o.air_temperature,o.air_humidity,
                       o.soil_temperature,o.soil_moisture,o.light_intensity,o.soil_ph
                FROM planting_batch b JOIN plot p ON p.id=b.plot_id JOIN cultivar c ON c.id=b.cultivar_id
                JOIN batch_stage s ON s.id=(SELECT st.id FROM batch_stage st WHERE st.batch_id=b.id ORDER BY started_at DESC LIMIT 1)
                LEFT JOIN observation o ON o.id=(SELECT ob.id FROM observation ob WHERE ob.batch_id=b.id AND ob.stage_id=s.id AND observation_status='VALID' ORDER BY sample_no DESC LIMIT 1)
                WHERE b.batch_status='ACTIVE'
                """+filter+" ORDER BY p.name,b.id",args.toArray()));
        String alertFrom = " FROM alert a JOIN planting_batch b ON b.id=a.batch_id JOIN plot p ON p.id=b.plot_id WHERE ";
        var open = store.views(store.rows("SELECT a.alert_status,COUNT(*) AS count"+alertFrom+"a.alert_status<>'CLOSED' AND b.batch_status='ACTIVE'"+filter+
                " GROUP BY a.alert_status ORDER BY a.alert_status",args.toArray()));
        var timeArgs = new ArrayList<Object>(List.of(dates.start(),dates.end())); timeArgs.addAll(args);
        long closed = store.count("SELECT COUNT(*)"+alertFrom+"a.alert_status='CLOSED' AND a.closed_at>=? AND a.closed_at<?"+filter,timeArgs.toArray());
        var harvest = store.views(store.rows("""
                SELECT DATE(DATE_ADD(h.harvested_at,INTERVAL 8 HOUR)) AS harvest_date,SUM(h.weight_kg) AS weight_kg,COUNT(*) AS record_count
                FROM v_valid_harvest h JOIN plot p ON p.id=h.plot_id WHERE h.harvested_at>=? AND h.harvested_at<?
                """+filter+" GROUP BY harvest_date ORDER BY harvest_date",timeArgs.toArray()));
        var total = harvest.stream().map(row -> new java.math.BigDecimal(row.get("weightKg").toString()))
                .reduce(java.math.BigDecimal.ZERO.setScale(2),java.math.BigDecimal::add).toPlainString();
        long openCount = open.stream().mapToLong(row -> Store.number(row.get("count"))).sum();
        return Map.of("current",rows,"pendingCollection",rows.stream().filter(row -> row.get("observationId")==null).count(),
                "openCounts",open,"openCount",openCount,"closedCount",closed,"harvest",harvest,"harvestKg",total,
                "startDate",startDate,"endDate",endDate,"refreshedAt",GrowthTime.now().atOffset(java.time.ZoneOffset.UTC).toString());
    }
}
