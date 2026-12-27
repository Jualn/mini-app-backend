package cn.jualn.miniapp.module.activity.service.registration;

import java.util.List;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.entity.ActivityRegistration;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityRegistrationMapper;
import cn.jualn.miniapp.module.activity.mapper.SubmittedRegistrationCount;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationForm;
import cn.jualn.miniapp.module.activity.service.query.ActivityStagePolicy;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.*;

/** Published form, occupied places and the rules for changing a form with registration history. */
@Service
@RequiredArgsConstructor
public class ActivityRegistrationForms {
    private final ActivityVisibility visibility;
    private final ActivityMapper activityMapper;
    private final ActivityRegistrationMapper registrationMapper;
    private final ActivityParticipationPolicy participationPolicy;
    private final TimelineService timelineService;

    public ActivityRegistrationForm getForm(Long activityId) {
        Activity a = activityMapper.selectRegistrationActivity(activityId);
        require(a != null && a.getDeletedAt() == null
                        && Integer.valueOf(1).equals(a.getPublishStatus()),
                "活动不可访问");
        visibility.requireVisible(activityId, UserContext.getUserId());
        return visibleForm(a, timeline(activityId), LocalDateTime.now(TimeConfig.BUSINESS_ZONE));
    }

    public Map<Long,ActivityRegistrationMapper.Recruitment> recruitment(List<Long> ids) {
        if(ids.isEmpty()) return Map.of();
        return registrationMapper.recruitment(ids).stream().collect(java.util.stream.Collectors.toMap(
                ActivityRegistrationMapper.Recruitment::activityId,java.util.function.Function.identity()));
    }

    public static String availability(String state, ActivityRegistrationMapper.Recruitment rule, Long count) {
        if(rule==null || !("OPEN".equals(state) || "FULL".equals(state))) return state;
        if(rule.paused()) return "CLOSED";
        return rule.limited() && count!=null && count>=500 ? "FULL" : state;
    }

    /** Caller has checked publication and audience for this activity. */
    public ActivityRegistrationForm visibleForm(Activity a, List<TimelineFact> nodes, LocalDateTime now) {
        var counts = registrationMapper.formCounts(a.getId());
        return new ActivityRegistrationForm(a.getId(), a.getFormVersion(), parse(a.getFormSchema()), a.getCapacity(),
                counts.submitted(), counts.frozen(), true,
                availability(state(a,now,nodes),recruitment(List.of(a.getId())).get(a.getId()),counts.submitted()));
    }

    List<TimelineFact> timeline(Long id) {
        return timelineService.listTimelinesByTarget(TargetType.ACTIVITY, id);
    }

    Map<Long, List<TimelineFact>> timelines(List<Long> activityIds) {
        return timelineService.listTimelinesByTargets(TargetType.ACTIVITY, activityIds);
    }

    String state(Activity a, LocalDateTime now) {
        if (a.getDeletedAt() != null) return "UNAVAILABLE";
        return state(a, now, timelineService.listTimelinesByTarget(TargetType.ACTIVITY, a.getId()));
    }

    String state(Activity a, LocalDateTime now, List<TimelineFact> nodes) {
        if (a.getDeletedAt() != null) return "UNAVAILABLE";
        // Capacity is checked separately for new places. A full form may still be edited by its registrant.
        return participationPolicy.evaluate(a.getPublishStatus(), a.getLifecycleStatus(), a.getRegistrationMode(),
                nodes,
                null, null, now, Boolean.TRUE.equals(a.getAllowRegistrationAfterStart()));
    }

    boolean hasPlatformForm(Activity activity) {
        return participationPolicy.platform(activity.getRegistrationMode()) && activity.getFormSchema() != null;
    }

    /** Writes and exports read the same form snapshot under the activity row lock. */
    Activity lockVisible(Long id) {
        Activity activity = activityMapper.lockRegistrationActivity(id);
        visibility.requireVisible(id, UserContext.requireUserId());
        require(activity != null, "活动不存在");
        return activity;
    }

    /** Caller already holds the activity row lock; even cancelled registrations freeze the form. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void validateFormChange(Long id, String oldSchema, String newSchema, Integer limit,
                                   Integer oldMode, Integer newMode, Integer participantMode) {
        require(limit == null || limit > 0, "平台收表限额必须大于0");
        if (newSchema != null) schema(parse(newSchema));
        if (exists(id)) {
            registrationConflict(participationPolicy.platform(oldMode) && participationPolicy.platform(newMode)
                            && Integer.valueOf(1).equals(participantMode),
                    "registration-configuration-conflict", "已有报名历史，不能移除平台报名能力或改变个人参与形式");
            registrationConflict(oldSchema != null && newSchema != null
                    && parse(oldSchema).path("fields").equals(parse(newSchema).path("fields")), "form-locked", "已有报名记录，表单字段已冻结");
        }
        registrationConflict(limit == null || count(id) <= limit, "registration-configuration-conflict", "限额不能低于当前有效提交数");
    }

    private boolean exists(Long id) {
        return registrationMapper.exists(Wrappers.<ActivityRegistration>lambdaQuery().eq(ActivityRegistration::getActivityId, id));
    }

    long count(Long id) {
        return registrationMapper.selectCount(Wrappers.<ActivityRegistration>lambdaQuery()
                .eq(ActivityRegistration::getActivityId, id).eq(ActivityRegistration::getStatus, 1));
    }

    public Map<Long, Long> countSubmittedByActivityIds(Collection<Long> activityIds) {
        if (activityIds == null || activityIds.isEmpty()) return Map.of();
        return registrationMapper.countSubmittedByActivityIds(activityIds).stream().collect(Collectors.toMap(
                SubmittedRegistrationCount::getActivityId,
                SubmittedRegistrationCount::getSubmittedCount));
    }

    boolean canCancel(Activity activity) {
        return canCancel(activity, LocalDateTime.now(TimeConfig.BUSINESS_ZONE),
                timelineService.listTimelinesByTarget(TargetType.ACTIVITY, activity.getId()));
    }

    boolean canCancel(Activity activity, LocalDateTime now, List<TimelineFact> nodes) {
        return participationPolicy.canCancel(activity.getLifecycleStatus(), activity.getDeletedAt() != null,
                Boolean.TRUE.equals(activity.getAllowRegistrationAfterStart()),
                nodes, now);
    }

    boolean invalidationOpen(Activity activity) {
        var timeline = timelineService.listTimelinesByTarget(TargetType.ACTIVITY, activity.getId());
        if (!Boolean.TRUE.equals(activity.getAllowRegistrationAfterStart()) && ActivityStagePolicy.main(timeline) == null) return false;
        return participationPolicy.canCancel(activity.getLifecycleStatus(), activity.getDeletedAt() != null,
                Boolean.TRUE.equals(activity.getAllowRegistrationAfterStart()), timeline, LocalDateTime.now(TimeConfig.BUSINESS_ZONE));
    }
}
