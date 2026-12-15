package cn.jualn.miniapp.module.officialcontent.service;

import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;


import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.officialcontent.bo.*;
import cn.jualn.miniapp.module.officialcontent.entity.OfficialContent;
import cn.jualn.miniapp.module.officialcontent.enums.*;
import cn.jualn.miniapp.module.officialcontent.mapper.OfficialContentMapper;
import cn.jualn.miniapp.web.PublicDisplay;

import java.time.*;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OfficialContentQueries implements OfficialContentService {
    private final CurrentAuthorization authorization;
    private final OfficialContentMapper mapper;
    private final cn.jualn.miniapp.module.media.api.MediaQueries mediaQueries;

    public OfficialContentPageBO list(OfficialContentCategory category, OfficialContentStatus status, String cursor, int size, boolean admin) {
        if (admin)
            authorization.require(cn.jualn.miniapp.common.security.AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "OFFICIAL_CONTENT", "official-content:read");
        if (size < 1 || size > 50) invalid("#/pageSize", "INVALID_VALUE", "pageSize must be 1..50");
        String selectedStatus = admin ? (status == null ? null : status.name()) : "PUBLISHED";
        String context = (admin ? "admin" : "public") + "/" + (category == null ? "*" : category.name()) + "/" + (selectedStatus == null ? "*" : selectedStatus);
        if (!admin && PublicDisplay.isAnonymousRead()) context += "/display";
        Long lastId = OfficialContentCursor.decode(cursor, context);
        String categoryCode = category == null ? null : category.name();
        List<OfficialContent> rows = mapper.list(categoryCode, selectedStatus, lastId, size + 1);
        boolean more = rows.size() > size;
        List<OfficialContent> page = more ? rows.subList(0, size) : rows;
        return new OfficialContentPageBO(page.stream().map(v -> result(v, List.of())).toList(), more,
                more ? OfficialContentCursor.encode(page.get(page.size() - 1).getId(), context) : null);
    }

    @Transactional(readOnly = true)
    public OfficialContentBO get(long id, boolean admin) {
        if (admin)
            authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "OFFICIAL_CONTENT", "official-content:read");
        OfficialContent entity = mapper.selectById(id);
        requireVisible(entity, admin);
        return result(entity, mediaQueries.listLinkedAttachments(TargetType.OFFICIAL_CONTENT, id));
    }

    @Override
    public boolean isPubliclyVisible(long id) {
        OfficialContent value = mapper.selectById(id);
        return value != null && "PUBLISHED".equals(value.getPublishStatus());
    }

    static OfficialContentBO result(OfficialContent entity, List<MediaAttachmentBO> attachments) {
        var images = attachments.stream().filter(v -> !Objects.equals(v.getId(), entity.getVideoAttachmentId())).toList();
        var video = attachments.stream().filter(v -> Objects.equals(v.getId(), entity.getVideoAttachmentId())).findFirst().orElse(null);
        return new OfficialContentBO(entity.getId(), entity.getTitle(), entity.getSummary(), entity.getBody(), entity.getPublisher(),
                entity.getCategory(), entity.getPublishStatus(), entity.getPublishedAt(), entity.getRevision(), images, video);
    }

    static void requireVisible(OfficialContent entity, boolean admin) {
        if (entity == null || (!admin && !"PUBLISHED".equals(entity.getPublishStatus())))
            throw ContractProblemException.notFound("Content is unavailable");
    }

    static void invalid(String pointer, String code, String detail) {
        throw ContractProblemException.validation(new ContractProblemException.Violation("body", pointer, code, detail));
    }
}
