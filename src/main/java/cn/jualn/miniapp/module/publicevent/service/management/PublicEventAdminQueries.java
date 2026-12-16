package cn.jualn.miniapp.module.publicevent.service.management;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 管理公共事项查询，不拥有写状态规则。 */
@Service
@RequiredArgsConstructor
public class PublicEventAdminQueries {
    private final CurrentAuthorization authorization;
    private final PublicEventMapper examInfoMapper;
    private final PublicEventDetails details;

    public AdminPublicEventPage pageAdminPublicEvents(AdminPublicEventQuery query) {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "PUBLIC_EVENT","public-event:read");

        int page = query.getPage() == null ? 1 : query.getPage();
        int size = query.getPageSize() == null ? 20 : query.getPageSize();
        if (page < 1 || size < 1 || size > 100 || !"-updatedAt".equals(query.getSort()))
            throw ContractProblemException.badRequest("请求参数错误");
        long offset = Math.multiplyExact((long) page - 1, size);
        var items = examInfoMapper.selectOperationsPage(query, offset, size).stream()
                .map(row -> new AdminPublicEventPage.Summary(row.getId(), row.getTitle(), row.getPublishStatus(),
                        row.getLifecycleStatus(), row.getUpdatedAt()))
                .toList();
        return AdminPublicEventPage.builder().items(items).page(page).pageSize(size)
                .totalItems(examInfoMapper.countOperationsPage(query)).build();
    }

    public PublicEventDetail getAdminPublicEvent(Long id) {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "PUBLIC_EVENT","public-event:read");
        return details.load(requireExam(id));
    }

    private PublicEvent requireExam(Long examId) {
        PublicEvent examInfo = examInfoMapper.selectByIdNotDeleted(examId);
        if (examInfo == null) {
            throw ContractProblemException.notFound("考试信息不存在");
        }
        return examInfo;
    }
}
