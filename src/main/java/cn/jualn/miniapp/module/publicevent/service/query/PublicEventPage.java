package cn.jualn.miniapp.module.publicevent.service.query;

import cn.jualn.miniapp.module.publicevent.model.PublicEventSummary;
import java.util.List;

/** 公开列表只返回卡片和与筛选条件绑定的游标。 */
public record PublicEventPage(List<PublicEventSummary> items, String nextCursor) {}
