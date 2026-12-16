package cn.jualn.miniapp.module.points.model.receipt;

import java.util.LinkedHashMap;
import java.util.Map;

/** Ordered, null-omitting fields for the existing JSON snapshots and receipt-compatible projections. */
public final class PointsSnapshotFields {
    private PointsSnapshotFields() {}

    public static Map<String,Object> wire(Object... nameValuePairs) {
        var result = new LinkedHashMap<String,Object>();
        for (int i = 0; i < nameValuePairs.length; i += 2) {
            if (nameValuePairs[i + 1] != null) result.put((String) nameValuePairs[i], nameValuePairs[i + 1]);
        }
        return result;
    }
}
