package cn.dragonfruit.growth.db;

import cn.dragonfruit.growth.api.Problem;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Repository
public class Store {
    private static final Set<String> JSON_FIELDS = Set.of("base_ranges", "stage_overrides", "effective_ranges", "threshold_snapshot", "judgments", "detail", "result_snapshot");
    private final DataMapper mapper;
    private final ObjectMapper json;

    public Store(DataMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    public List<Map<String, Object>> rows(String sql, Object... args) {
        return mapper.query(new Statement(sql, Arrays.asList(args)));
    }

    public Map<String, Object> first(String sql, Object... args) {
        var results = rows(sql, args);
        return results.isEmpty() ? null : results.get(0);
    }

    public Map<String, Object> require(String subject, String sql, Object... args) {
        var row = first(sql, args);
        if (row == null) throw Problem.missing(subject);
        return row;
    }

    public long count(String sql, Object... args) {
        return number(rows(sql, args).get(0).values().iterator().next());
    }

    public long insert(String sql, Object... args) {
        var query = new Statement(sql, Arrays.asList(args));
        mapper.insert(query);
        return query.getGeneratedId();
    }

    public int update(String sql, Object... args) {
        return mapper.update(new Statement(sql, Arrays.asList(args)));
    }

    public static long number(Object value) {
        return ((Number) value).longValue();
    }

    public static boolean truth(Object value) {
        return value instanceof Boolean b ? b : value != null && number(value) != 0;
    }

    public static LocalDateTime time(Object value) {
        if (value instanceof Timestamp timestamp) return timestamp.toLocalDateTime();
        return (LocalDateTime) value;
    }

    public String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid JSON value", e);
        }
    }

    public JsonNode decode(Object value) {
        try {
            return value == null ? json.nullNode() : json.readTree(value.toString());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid JSON stored in the database", e);
        }
    }

    public Map<String, Object> view(Map<String, Object> row) {
        if (row == null) return null;
        Map<String, Object> view = new LinkedHashMap<>();
        row.forEach((key, value) -> view.put(camel(key), display(key, value)));
        return view;
    }

    public List<Map<String, Object>> views(List<Map<String, Object>> rows) {
        return rows.stream().map(this::view).toList();
    }

    private Object display(String key, Object value) {
        if (value == null) return null;
        if (JSON_FIELDS.contains(key)) return decode(value);
        if (value instanceof BigDecimal decimal) return decimal.toPlainString();
        if (value instanceof LocalDateTime || value instanceof Timestamp) return time(value).atOffset(ZoneOffset.UTC).toString();
        if (key.equals("id") || key.endsWith("_id") || key.endsWith("_by")) return value.toString();
        return value;
    }

    private String camel(String name) {
        String[] segments = name.split("_");
        StringBuilder result = new StringBuilder(segments[0]);
        for (int i = 1; i < segments.length; i++) {
            result.append(Character.toUpperCase(segments[i].charAt(0))).append(segments[i].substring(1));
        }
        return result.toString();
    }
}
