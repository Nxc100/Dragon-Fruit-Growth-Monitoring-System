package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Problem;
import cn.dragonfruit.growth.db.Store;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ObservationTrends {
    private final Store store;
    private final PlantAccess access;

    public ObservationTrends(Store store, PlantAccess access) {
        this.store = store;
        this.access = access;
    }

    public Trend internal(Actor actor, long batchId, Metric metric, String window, LocalDate date) {
        access.batch(actor, batchId);
        return aggregate(batchId, metric, window, date, false);
    }

    public Trend published(long batchId, Metric metric, String window, LocalDate date) {
        store.require("公开批次", "SELECT id FROM planting_batch WHERE id=? AND is_published=1 AND batch_status='ACTIVE'", batchId);
        return aggregate(batchId, metric, window, date, true);
    }

    private Trend aggregate(long batchId, Metric metric, String window, LocalDate date, boolean published) {
        LocalDate first;
        LocalDate end;
        boolean hourly = "DAY".equals(window);
        switch (window) {
            case "DAY" -> { first = date; end = date.plusDays(1); }
            case "WEEK" -> { first = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); end = first.plusDays(7); }
            case "MONTH" -> { first = date.withDayOfMonth(1); end = first.plusMonths(1); }
            default -> throw Problem.invalid("请选择日、周或月的趋势范围");
        }
        String pattern = hourly ? "%Y-%m-%d %H:00:00" : "%Y-%m-%d 00:00:00";
        String visibility = published ? """
                AND EXISTS (SELECT 1 FROM planting_batch b WHERE b.id=o.batch_id AND b.is_published=1 AND b.batch_status='ACTIVE')
                """ : "";
        var rows = store.rows("""
                SELECT DATE_FORMAT(DATE_ADD(o.observed_at,INTERVAL 8 HOUR),?) AS bucket,
                    ROUND(AVG(o.%s),2) AS average,COUNT(*) AS samples
                FROM observation o
                WHERE o.batch_id=? AND o.observation_status='VALID' AND o.observed_at>=? AND o.observed_at<?
                %s GROUP BY bucket ORDER BY bucket
                """.formatted(metric.column, visibility), pattern, batchId, GrowthTime.start(first), GrowthTime.start(end));
        Map<LocalDateTime, Map<String, Object>> indexed = new HashMap<>();
        rows.forEach(row -> indexed.put(LocalDateTime.parse(row.get("bucket").toString().replace(' ', 'T')), row));
        List<Bucket> buckets = new ArrayList<>();
        for (var time = first.atStartOfDay(); time.isBefore(end.atStartOfDay()); time = hourly ? time.plusHours(1) : time.plusDays(1)) {
            var observed = indexed.get(time);
            var aligned = time.atZone(GrowthTime.BUSINESS_ZONE).toOffsetDateTime().toString();
            buckets.add(observed == null ? new Bucket(aligned, null, 0)
                    : new Bucket(aligned, observed.get("average").toString(), Store.number(observed.get("samples"))));
        }
        return new Trend(metric.name(), metric.unit, buckets);
    }

    public record Trend(String metricCode, String unit, List<Bucket> items) {}
    public record Bucket(String bucketStart, String average, long sampleCount) {}
}
