package cn.jualn.miniapp.module.publicevent.web.management;

import java.util.List;

public record AdminPublicEventPageResponse(
        List<AdminPublicEventSummaryResponse> items,
        int page,
        int pageSize,
        long totalItems) {}
