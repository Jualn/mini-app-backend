package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.activity.service.query.ActivityStagePolicy;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import java.time.LocalDateTime;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityRegistrationMapper;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ActivityServiceAttendanceAccess {
    private final ActivityMapper activities;
    private final ActivityRegistrationMapper registrations;
    private final CurrentAuthorization authorization;
    private final TimelineService timeline;

    public record RecognitionWindow(boolean available, boolean started, boolean ended) {}

    /** Current main schedule is read once per item; a cancelled or unknown activity cannot certify a service end. */
    public RecognitionWindow recognitionWindow(long activityId, LocalDateTime utcNow) {
        var activity = activities.selectByIdNotDeleted(activityId);
        if (activity == null || Integer.valueOf(2).equals(activity.getLifecycleStatus()))
            return new RecognitionWindow(false, false, false);
        var nodes = timeline.listTimelinesByTarget(TargetType.ACTIVITY, activityId);
        var main = ActivityStagePolicy.main(nodes);
        if (main == null) return new RecognitionWindow(false, false, false);
        var now = PlatformTime.fromUtc(utcNow);
        boolean started = Integer.valueOf(1).equals(main.getStartPrecision())
                ? !now.toLocalDate().isBefore(main.getStartTime().toLocalDate()) : !now.isBefore(main.getStartTime());
        return new RecognitionWindow(true, started, started && "ENDED".equals(ActivityStagePolicy.state(activity.getLifecycleStatus(), nodes, now)));
    }

    public void lock(long activityId) {
        if (activities.selectForUpdate(activityId)==null) throw ContractProblemException.notFound("资源不存在");
    }

    public void requireNotCancelled(long activityId, boolean lock) {
        var activity = lock ? activities.selectForUpdate(activityId) : activities.selectByIdNotDeleted(activityId);
        if (activity == null) throw ContractProblemException.notFound("资源不存在");
        if (Integer.valueOf(2).equals(activity.getLifecycleStatus())) {
            throw ContractProblemException.conflict("service-state-conflict", "关联活动已经取消");
        }
    }

    public long submittedUser(long activityId, long registrationId) {
        var registration = registrations.selectById(registrationId);
        if (registration == null || !Long.valueOf(activityId).equals(registration.getActivityId())
                || !Integer.valueOf(1).equals(registration.getStatus())) {
            throw ContractProblemException.notFound("资源不存在");
        }
        return registration.getUserId();
    }

    public void requireRegistrationRead(long actor) {
        authorization.requireActivityRegistrationRead(actor);
    }
}
