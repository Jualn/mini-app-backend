package cn.jualn.miniapp.module.activity.model.query;

import java.util.List;

/** Public Activity cursor page independent of the legacy numeric cursor response. */
public record ActivityDiscoveryPage(
        List<ActivityListItem> items,
        String nextCursor) {
}
