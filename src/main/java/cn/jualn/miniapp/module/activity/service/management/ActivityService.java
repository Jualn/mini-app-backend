package cn.jualn.miniapp.module.activity.service.management;

import cn.jualn.miniapp.module.activity.model.management.CreateActivity;
import cn.jualn.miniapp.module.activity.model.management.UpdateActivity;


/** Retired user-write compatibility. Operations reject; supported capabilities are separate. */
public interface ActivityService {
    Long createActivity(CreateActivity command);
    void updateActivity(UpdateActivity command);
    void removeActivity(Long id);
}
