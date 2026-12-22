package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Problem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.Map;

public enum Metric {
    AIR_TEMPERATURE("air_temperature", "空气温度", "°C", null, null),
    AIR_HUMIDITY("air_humidity", "空气湿度", "%RH", 0, 100),
    SOIL_TEMPERATURE("soil_temperature", "土壤温度", "°C", null, null),
    SOIL_MOISTURE("soil_moisture", "土壤湿度", "%", 0, 100),
    LIGHT_INTENSITY("light_intensity", "光照强度", "lx", 0, null),
    SOIL_PH("soil_ph", "土壤 pH", "pH", 0, 14);

    public final String column;
    public final String label;
    public final String unit;
    private final Integer minimum;
    private final Integer maximum;

    Metric(String column, String label, String unit, Integer minimum, Integer maximum) {
        this.column = column;
        this.label = label;
        this.unit = unit;
        this.minimum = minimum;
        this.maximum = maximum;
    }

    public BigDecimal input(JsonNode node) {
        BigDecimal number;
        try {
            String text = node.asText();
            if (!text.matches("-?[0-9]{1,10}(\\.[0-9]{1,2})?")) throw new NumberFormatException();
            number = new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
        } catch (NumberFormatException e) {
            throw Problem.invalid(label + "需填写有效数值，最多两位小数");
        }
        if ((minimum != null && number.compareTo(BigDecimal.valueOf(minimum)) < 0)
                || (maximum != null && number.compareTo(BigDecimal.valueOf(maximum)) > 0)) {
            throw Problem.invalid(label + "超出可用范围");
        }
        return number;
    }

    public ObjectNode range(JsonNode input, JsonNode previous, String source) {
        var lower = input(input.path("lower"));
        var upper = input(input.path("upper"));
        if (lower.compareTo(upper) >= 0) throw Problem.invalid(label + "的下限必须小于上限");
        boolean unchanged = previous.has("lower") && previous.has("upper")
                && lower.compareTo(decimal(previous.path("lower"))) == 0 && upper.compareTo(decimal(previous.path("upper"))) == 0;
        long oldVersion = previous.path("ruleVersion").asLong();
        return JsonNodeFactory.instance.objectNode().put("lower", lower.toPlainString()).put("upper", upper.toPlainString())
                .put("unit", unit).put("ruleVersion", unchanged ? oldVersion : oldVersion + 1).put("source", source);
    }

    public static Metric read(String code) {
        try {
            return valueOf(code);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw Problem.invalid("监测指标无效");
        }
    }

    public static BigDecimal decimal(JsonNode node) {
        return new BigDecimal(node.asText());
    }

    public static Map<Metric, BigDecimal> values(JsonNode measurement) {
        var values = new EnumMap<Metric, BigDecimal>(Metric.class);
        for (var metric : values()) values.put(metric, metric.input(measurement.path(metric.name())));
        return values;
    }

    public String judge(BigDecimal input, JsonNode range) {
        if (input.compareTo(decimal(range.path("lower"))) < 0) return "LOW";
        if (input.compareTo(decimal(range.path("upper"))) > 0) return "HIGH";
        return "NORMAL";
    }

    public BigDecimal outside(JsonNode range) {
        var lower = decimal(range.path("lower")).subtract(BigDecimal.valueOf(0.01));
        var upper = decimal(range.path("upper")).add(BigDecimal.valueOf(0.01));
        if (lower.precision() <= 12 && (minimum == null || lower.compareTo(BigDecimal.valueOf(minimum)) >= 0)) return lower;
        if (upper.precision() <= 12 && (maximum == null || upper.compareTo(BigDecimal.valueOf(maximum)) <= 0)) return upper;
        return null;
    }
}
