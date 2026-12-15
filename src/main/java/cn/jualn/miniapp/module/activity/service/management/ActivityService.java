package cn.jualn.miniapp.module.activity.service.management;

import cn.jualn.miniapp.module.activity.model.query.ActivityCreateBO;
import cn.jualn.miniapp.module.activity.model.query.ActivityUpdateBO;


/** Retired user-write compatibility. Operations reject; supported capabilities are separate. */
public interface ActivityService {
    Long createActivity(ActivityCreateBO command);
    void updateActivity(ActivityUpdateBO command);
    void removeActivity(Long id);
}
