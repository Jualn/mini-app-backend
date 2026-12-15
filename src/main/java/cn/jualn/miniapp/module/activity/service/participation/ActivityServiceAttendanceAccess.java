package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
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
