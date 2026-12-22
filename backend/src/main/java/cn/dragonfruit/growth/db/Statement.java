package cn.dragonfruit.growth.db;

import java.util.List;

/** SQL syntax comes from source code; values are passed separately through MyBatis bindings. */
public final class Statement {
    private final String template;
    private final List<Object> values;
    private Long generatedId;

    public Statement(String template, List<Object> values) {
        this.template = template;
        this.values = values;
    }

    public List<Object> getValues() {
        return values;
    }

    public Long getGeneratedId() {
        return generatedId;
    }

    public void setGeneratedId(Long generatedId) {
        this.generatedId = generatedId;
    }

    public static String bind(Statement query) {
        var fragments = query.template.split("\\?", -1);
        if (fragments.length != query.values.size() + 1) {
            throw new IllegalArgumentException("SQL parameter count does not match statement");
        }
        var sql = new StringBuilder(fragments[0]);
        for (int i = 0; i < query.values.size(); i++) {
            sql.append("#{values[").append(i).append("]}").append(fragments[i + 1]);
        }
        return sql.toString();
    }
}
