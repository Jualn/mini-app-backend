package cn.jualn.miniapp.module.points.model;

import cn.jualn.miniapp.common.pagination.AdminIdCursorCodec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;

public record PointsPage(String group, int offset, int limit) {
    public static PointsPage page(String resource, long actor, int limit, String cursor, Object... filters) {
        if (limit < 1 || limit > 100) throw invalid("limit");
        String group = resource + "-" + hash(actor + ":" + java.util.Arrays.toString(filters)).substring(0, 16);
        Long decoded = AdminIdCursorCodec.decode(cursor, group);
        if (decoded != null && decoded > Integer.MAX_VALUE - limit) throw invalid("cursor");
        return new PointsPage(group, decoded == null ? 0 : decoded.intValue(), limit);
    }

    public record PageResult<T>(List<T> items, @com.fasterxml.jackson.annotation.JsonInclude(
            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS) String nextCursor) {}

    public <T> PageResult<T> fromWindow(List<T> rows) {
        boolean more = rows.size() > limit;
        return new PageResult<>(more ? rows.subList(0, limit) : rows,
                more ? AdminIdCursorCodec.encode(group, (long) offset + limit) : null);
    }

    public <T> PageResult<T> sliceResult(List<T> rows) {
        int start = Math.min(offset, rows.size());
        return fromWindow(rows.subList(start, Math.min(start + fetch(), rows.size())));
    }

    public int fetch() { return limit + 1; }

    public <T> List<T> sliceItems(List<T> items) {
        int start = Math.min(offset, items.size());
        return items.subList(start, Math.min(start + limit, items.size()));
    }

    public String nextCursor(int total) {
        return total - offset > limit ? AdminIdCursorCodec.encode(group, (long) offset + limit) : null;
    }

    public Map<String,Object> slice(List<Map<String,Object>> all) {
        int start = Math.min(offset, all.size());
        return result(all.subList(start, Math.min(start + fetch(), all.size())));
    }

    public Map<String,Object> result(List<Map<String,Object>> rows) {
        var result = new LinkedHashMap<String,Object>();
        boolean more = rows.size() > limit;
        result.put("items", more ? rows.subList(0, limit) : rows);
        result.put("nextCursor", more ? AdminIdCursorCodec.encode(group, (long) offset + limit) : null);
        return result;
    }
}
