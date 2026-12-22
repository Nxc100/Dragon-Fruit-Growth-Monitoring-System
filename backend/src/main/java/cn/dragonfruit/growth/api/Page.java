package cn.dragonfruit.growth.api;

import java.util.List;

public record Page(int page, int pageSize) {
    public Page {
        if (page < 1 || pageSize < 1 || pageSize > 100) throw Problem.invalid("页码或每页条数无效");
    }

    public long offset() {
        return (long) (page - 1) * pageSize;
    }

    public Result result(List<?> items, long total) {
        return new Result(items, page, pageSize, total);
    }

    public record Result(List<?> items, int page, int pageSize, long total) {}
}
