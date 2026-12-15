package cn.jualn.miniapp.module.activity.service.query;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.entity.Activity;

/** Publication gate shared by Activity entry points; lifecycle state is not a publication predicate. */
public final class PublishedActivity {
    private PublishedActivity() {}

    public static void require(Activity activity) {
        if (activity == null || activity.getDeletedAt() != null
                || !Integer.valueOf(1).equals(activity.getPublishStatus())) {
            throw ContractProblemException.notFound("活动不存在");
        }
    }
}
