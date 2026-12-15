package cn.jualn.miniapp.module.activity.service.query;

import cn.jualn.miniapp.module.activity.service.query.PublishedActivity;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 公开访问不等于受众发现筛选或正式报名资格；结束/取消不撤回已发布详情。 */
@Service
@RequiredArgsConstructor
public class ActivityPublicAccess {
    private final cn.jualn.miniapp.module.activity.api.ActivityVisibility visibility;
    private final ActivityMapper activities;

    public boolean isPubliclyVisible(Long id) {
        return id != null && activities.existsPublicById(id) && visibility.visible(id,cn.jualn.miniapp.common.constant.UserContext.getUserId());
    }

    public void require(Long id, boolean mutation) {
        Activity activity = id == null ? null : mutation
                ? activities.selectForUpdate(id) : activities.selectByIdNotDeleted(id);
        PublishedActivity.require(activity);
        visibility.requireVisible(id,cn.jualn.miniapp.common.constant.UserContext.getUserId());
    }

}
