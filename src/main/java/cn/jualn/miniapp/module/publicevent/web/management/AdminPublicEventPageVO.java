package cn.jualn.miniapp.module.publicevent.web.management;

import java.util.List;

public record AdminPublicEventPageVO(
        List<AdminPublicEventListVO> items,
        int page,
        int pageSize,
        long totalItems) {}
