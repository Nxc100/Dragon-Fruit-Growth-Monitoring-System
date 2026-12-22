package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Problem;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class MetricTest {
    private final JsonNodeFactory json = JsonNodeFactory.instance;

    @Test
    void thresholdsIncludeBothEndpointsAndRevisionOnlyTracksChangedBounds() {
        var metric = Metric.SOIL_MOISTURE;
        var values = json.objectNode().put("lower", "40.00").put("upper", "70.00");
        var original = metric.range(values, json.missingNode(), "BASE");
        assertEquals("NORMAL", metric.judge(new BigDecimal("40.00"), original));
        assertEquals("NORMAL", metric.judge(new BigDecimal("70.00"), original));
        assertEquals("LOW", metric.judge(new BigDecimal("39.99"), original));
        assertEquals("HIGH", metric.judge(new BigDecimal("70.01"), original));
        var inherited = metric.range(values, original, "STAGE");
        assertEquals(1, inherited.path("ruleVersion").asInt());
        assertEquals(2, metric.range(values.put("lower", "45"), inherited, "STAGE").path("ruleVersion").asInt());
    }

    @Test
    void measurementPrecisionAndBoundsAreValidatedInApplication() {
        assertThrows(Problem.class, () -> Metric.SOIL_PH.input(json.textNode("14.01")));
        assertThrows(Problem.class, () -> Metric.AIR_HUMIDITY.input(json.textNode("25.001")));
        assertThrows(Problem.class, () -> Metric.LIGHT_INTENSITY.input(json.textNode("-1")));
        assertEquals(new BigDecimal("-1.00"), Metric.AIR_TEMPERATURE.input(json.textNode("-1")));
    }

    @Test
    void shanghaiDateRangeUsesInclusiveDayAndExclusiveNextMidnightInUtc() {
        var day = LocalDate.of(2026, 12, 10);
        var range = GrowthTime.dates(day, day);
        assertEquals(LocalDateTime.parse("2026-12-09T16:00:00"), range.start());
        assertEquals(LocalDateTime.parse("2026-12-10T16:00:00"), range.end());
    }
}
