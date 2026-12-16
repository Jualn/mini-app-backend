package cn.jualn.miniapp.module.publicevent.web.management;

import java.time.OffsetDateTime;

public record AdminPublicEventSummaryResponse(
        String publicEventId,
        String title,
        String publishStatus,
        String lifecycleStatus,
        OffsetDateTime updatedAt) {}
