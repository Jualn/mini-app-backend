package cn.jualn.miniapp.module.activity.service.management;

import cn.jualn.miniapp.module.activity.model.management.AdminActivityDetail;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityListItem;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityPage;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityQuery;
import cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService;
import cn.jualn.miniapp.module.activity.service.query.ActivityStagePolicy;
import cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.activity.mapper.AdminActivityListRow;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.eventcontent.service.EventContentService;
import cn.jualn.miniapp.module.activity.model.ActivityCategory;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 管理活动查询，不拥有草稿或生命周期写入。
 */
@Service
@RequiredArgsConstructor
public class ActivityAdminQueries {
    private final cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement participation;
    private final CurrentAuthorization authorization;
    private final EventContentService eventContentService;
    private final ActivityMapper activityMapper;
    private final ActivityEnrollmentService activityEnrollmentService;
    private final MediaQueries mediaQueries;
    private final TimelineService timelineService;

    public AdminActivityPage pageAdminActivities(AdminActivityQuery query) {
        var scope = participation.adminScope(AdminStpUtil.STP_LOGIC.getLoginIdAsLong())
                .restrict(query.getOwnerOrganizationId(), query.getParticipationCategory());

        int page = query.getPage() == null ? 1 : query.getPage();
        int pageSize = query.getPageSize() == null ? 20 : query.getPageSize();
        Long keywordId = parseId(query.getKeyword());
        List<AdminActivityListRow> rows = activityMapper.selectAdminActivityPage(
                scope, query.isDeleted(), query.getPublishStatus(),
                query.getLifecycleStatus(),
                query.getKeyword(),
                keywordId,
                (page - 1) * pageSize,
                pageSize);
        var now = java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        var timelines = timelineService.listTimelinesByTargets(TargetType.ACTIVITY, rows.stream().map(AdminActivityListRow::getId).toList());
        var owners=participation.owners(rows.stream().map(AdminActivityListRow::getId).toList());
        List<AdminActivityListItem> items = rows.stream().map(row -> {
            var item = toAdminListItem(row);
            item.setOwner(owners.get(row.getId()));
            item.setDeletedAt(row.getDeletedAt());
            item.setEvaluatedAt(now);
            var nodes = timelines.getOrDefault(row.getId(), List.of());
            item.setStageState(ActivityStagePolicy.state(row.getLifecycleStatus(), nodes, now));
            item.setMainScheduleNode(ActivityStagePolicy.main(nodes));
            return item;
        }).toList();
        if(scope.organizations().containsKey("VOLUNTEERING"))
            participation.addVolunteerProgress(items,cn.jualn.miniapp.common.time.PlatformTime.toUtc(now));
        long totalItems = activityMapper.countAdminActivities(
                scope, query.isDeleted(), query.getPublishStatus(), query.getLifecycleStatus(), query.getKeyword(), keywordId);

        return AdminActivityPage.builder()
                .items(items)
                .page(page)
                .pageSize(pageSize)
                .totalItems(totalItems)
                .build();
    }

    public AdminActivityDetail getAdminActivityDetail(Long id) {
        participation.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(),id,"activity:read");
        return readAfterWrite(id);
    }

    AdminActivityDetail readAfterWrite(Long id) {
        Activity activity = activityMapper.selectAdminActivityById(id);
        if (activity == null) {
            throw ContractProblemException.notFound("活动不存在");
        }
        // The caller has already authorized this management target. A recycled activity
        // keeps its linked facts, but must not pass the live-subject check used by public reads.
        boolean recycled = activity.getDeletedAt() != null;
        var detail = AdminActivityDetail.builder()
                .deletedAt(activity.getDeletedAt()).deletedBy(activity.getDeletedBy())
                .allowRegistrationAfterStart(activity.getAllowRegistrationAfterStart())
                .contractVersion(activity.getContractVersion()).lifecycleStatus(activity.getLifecycleStatus()).formVersion(activity.getFormVersion())
                .formSchema(ActivityFormPolicy.parse(activity.getFormSchema()))
                .cancelledAt(activity.getCancelledAt()).cancelReason(activity.getCancelReason())
                .publishStatus(activity.getPublishStatus())
                .summary(activity.getSummary()).audienceSummary(activity.getAudienceSummary())
                .audienceDepartmentIds(activity.getAudienceDepartmentIds()).contactsJson(activity.getContactsJson())
                .registrationMode(activity.getRegistrationMode()).participantMode(activity.getParticipantMode())
                .capacityUnit(activity.getCapacityUnit()).coverAttachmentId(activity.getCoverAttachmentId())
                .sections(eventContentService.sections(TargetType.ACTIVITY, id))
                .actions(eventContentService.actions(TargetType.ACTIVITY, id))
                .id(activity.getId())
                .userId(activity.getUserId())
                .title(activity.getTitle())
                .location(activity.getLocation())
                .category(ActivityCategory.fromCode(activity.getCategory()))
                .organizer(activity.getOrganizer())
                .officialCapacity(activity.getCapacity())
                .commentCount(activity.getCommentCount())
                .likeCount(activityMapper.countLikes(id))
                .viewCount(activity.getViewCount())
                .subscriberCount(activityEnrollmentService.countActiveSubscribers(id))
                .notifyEnabledSubscriberCount(activityEnrollmentService.countNotifyEnabledSubscribers(id))
                .publishedAt(activity.getPublishedAt())
                .createdAt(activity.getCreatedAt())
                .updatedAt(activity.getUpdatedAt())
                .attachments(recycled ? mediaQueries.listLinkedAttachments(TargetType.ACTIVITY, id)
                        : mediaQueries.listAttachments(TargetType.ACTIVITY, id))
                .timeline(recycled ? timelineService.listTimelinesByTargets(TargetType.ACTIVITY, List.of(id))
                        .getOrDefault(id, List.of()) : timelineService.listTimelinesByTarget(TargetType.ACTIVITY, id))
                .build();
        participation.detail(detail);
        return detail;
    }

    public AdminActivityDetail getAdminActivityDraft(Long id) {
        return getAdminActivityDetail(id);
    }

    private Long parseId(String keyword) {
        if (keyword == null) {
            return null;
        }
        try {
            return Long.valueOf(keyword);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private AdminActivityListItem toAdminListItem(AdminActivityListRow row) {
        return AdminActivityListItem.builder()
                .id(row.getId())
                .title(row.getTitle())
                .summary(row.getSummary())
                .category(ActivityCategory.fromCode(row.getCategory()))
                .publishStatus(row.getPublishStatus())
                .lifecycleStatus(row.getLifecycleStatus())
                .organizer(row.getOrganizer())
                .location(row.getLocation())
                .subscriberCount(row.getSubscriberCount())
                .capacity(row.getCapacity())
                .startTime(row.getStartTime())
                .endTime(row.getEndTime())
                .enrollDeadline(row.getEnrollDeadline())
                .viewCount(row.getViewCount())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

}
