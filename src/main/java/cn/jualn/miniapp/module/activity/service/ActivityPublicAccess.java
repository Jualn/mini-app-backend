package cn.jualn.miniapp.module.activity.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 公开访问不等于受众发现筛选或正式报名资格；结束/取消不撤回已发布详情。 */
@Service
@RequiredArgsConstructor
public class ActivityPublicAccess {
    private final cn.jualn.miniapp.module.points.service.hours.ActivityParticipation participation;
    private final ActivityMapper activities;

    public boolean isPubliclyVisible(Long id) {
        return id != null && activities.existsPublicById(id) && participation.visible(id,cn.jualn.miniapp.common.constant.UserContext.getUserId());
    }

    public void require(Long id, boolean mutation) {
        Activity activity = id == null ? null : mutation
                ? activities.selectForUpdate(id) : activities.selectByIdNotDeleted(id);
        requirePublished(activity);
        participation.requireVisible(id,cn.jualn.miniapp.common.constant.UserContext.getUserId());
    }

    public static void requirePublished(Activity activity) {
        if (activity == null || activity.getDeletedAt() != null
                || !Integer.valueOf(1).equals(activity.getPublishStatus())) {
            throw ContractProblemException.notFound("活动不存在");
        }
    }
}
