package cn.jualn.miniapp.module.points.model;

import cn.jualn.miniapp.common.pagination.AdminIdCursorCodec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProtocol.hash;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProtocol.invalid;

public record PointsPage(String group, int offset, int limit) {
    public static PointsPage page(String resource, long actor, int limit, String cursor, Object... filters) {
        if (limit < 1 || limit > 100) throw invalid("limit");
        String group = resource + "-" + hash(actor + ":" + java.util.Arrays.toString(filters)).substring(0, 16);
        Long decoded = AdminIdCursorCodec.decode(cursor, group);
        if (decoded != null && decoded > Integer.MAX_VALUE - limit) throw invalid("cursor");
        return new PointsPage(group, decoded == null ? 0 : decoded.intValue(), limit);
    }

    public int fetch() { return limit + 1; }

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
