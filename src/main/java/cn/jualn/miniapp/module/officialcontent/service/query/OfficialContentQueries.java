package cn.jualn.miniapp.module.officialcontent.service.query;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.officialcontent.api.OfficialContentVisibility;
import cn.jualn.miniapp.module.officialcontent.entity.OfficialContent;
import cn.jualn.miniapp.module.officialcontent.mapper.OfficialContentMapper;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentCategory;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentDetail;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentStatus;
import cn.jualn.miniapp.web.PublicDisplay;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OfficialContentQueries implements OfficialContentVisibility {
    private final CurrentAuthorization authorization;
    private final OfficialContentMapper mapper;
    private final MediaQueries mediaQueries;

    public OfficialContentPage listPublished(OfficialContentCategory category, String cursor, int size) {
        requirePageSize(size);
        String context = "public/" + (category == null ? "*" : category.name()) + "/PUBLISHED";
        if (PublicDisplay.isAnonymousRead()) context += "/display";
        return page(category, "PUBLISHED", cursor, size, context);
    }

    public OfficialContentPage listManaged(OfficialContentCategory category, OfficialContentStatus status,
            String cursor, int size) {
        requireManager();
        requirePageSize(size);
        String context = "admin/" + (category == null ? "*" : category.name()) + "/"
                + (status == null ? "*" : status.name());
        return page(category, status == null ? null : status.name(), cursor, size, context);
    }

    private OfficialContentPage page(OfficialContentCategory category, String selectedStatus,
            String cursor, int size, String context) {
        Long lastId = OfficialContentCursor.decode(cursor, context);
        String categoryCode = category == null ? null : category.name();
        List<OfficialContent> rows = mapper.list(categoryCode, selectedStatus, lastId, size + 1);
        boolean more = rows.size() > size;
        List<OfficialContent> page = more ? rows.subList(0, size) : rows;
        return new OfficialContentPage(page.stream().map(row -> new OfficialContentPage.Summary(
                row.getId(), row.getTitle(), row.getSummary(), row.getPublisher(), row.getCategory(),
                row.getPublishStatus(), row.getPublishedAt())).toList(), more,
                more ? OfficialContentCursor.encode(page.get(page.size() - 1).getId(), context) : null);
    }

    @Transactional(readOnly = true)
    public OfficialContentDetail getPublished(long id) {
        OfficialContent entity = mapper.selectById(id);
        if (!published(entity)) throw ContractProblemException.notFound("Content is unavailable");
        return detail(entity);
    }

    @Transactional(readOnly = true)
    public OfficialContentDetail getManaged(long id) {
        requireManager();
        OfficialContent entity = mapper.selectById(id);
        if (entity == null) throw ContractProblemException.notFound("Content is unavailable");
        return detail(entity);
    }

    private OfficialContentDetail detail(OfficialContent entity) {
        return OfficialContentDetail.from(entity,
                mediaQueries.listLinkedAttachments(TargetType.OFFICIAL_CONTENT, entity.getId()));
    }

    @Override
    public boolean isPubliclyVisible(long id) {
        return published(mapper.selectById(id));
    }

    private static boolean published(OfficialContent value) {
        return value != null && "PUBLISHED".equals(value.getPublishStatus());
    }

    private void requireManager() {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "OFFICIAL_CONTENT", "official-content:read");
    }

    private static void requirePageSize(int size) {
        if (size < 1 || size > 50)
            throw ContractProblemException.validation(new ContractProblemException.Violation(
                    "body", "#/pageSize", "INVALID_VALUE", "pageSize must be 1..50"));
    }
}
