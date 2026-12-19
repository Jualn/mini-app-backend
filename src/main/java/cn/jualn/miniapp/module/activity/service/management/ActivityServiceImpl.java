package cn.jualn.miniapp.module.activity.service.management;

import cn.jualn.miniapp.module.activity.model.management.CreateActivity;
import cn.jualn.miniapp.module.activity.model.management.UpdateActivity;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cn.jualn.miniapp.module.activity.service.management.ActivityService;

/**
 * Retired ordinary-user write adapter; never owns supported event state changes.
 */
@Service
public class ActivityServiceImpl implements ActivityService {

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createActivity(CreateActivity command) {
        throw ContractProblemException.conflict("conflict", "活动由运维管理，请使用管理端接口");
    }

    /**
     * 旧用户写入口已停用；事项统一由独立管理端身份维护。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateActivity(UpdateActivity command) {
        throw ContractProblemException.conflict("conflict", "活动由运维管理，请使用管理端接口");
    }

    /**
     * 旧用户写入口已停用；事项统一由独立管理端身份维护。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeActivity(Long id) {
        throw ContractProblemException.conflict("conflict", "活动由运维管理，请使用管理端接口");
    }
}
