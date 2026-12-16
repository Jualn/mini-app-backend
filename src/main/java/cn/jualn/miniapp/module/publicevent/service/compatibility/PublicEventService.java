package cn.jualn.miniapp.module.publicevent.service.compatibility;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Retired ordinary-user write adapter; never owns supported event state changes. */
@Service
public class PublicEventService {

    @Transactional(rollbackFor = Exception.class)
    public Long createExam(LegacyEventCreation command) {
        throw ContractProblemException.conflict("conflict", "公共事项由运维管理，请使用管理端接口");
    }

    /** 旧用户写入口已停用；事项统一由独立管理端身份维护。 */
    @Transactional(rollbackFor = Exception.class)
    public void updateExam(LegacyEventUpdate command) {
        throw ContractProblemException.conflict("conflict", "公共事项由运维管理，请使用管理端接口");
    }

    /** 旧用户写入口已停用；事项统一由独立管理端身份维护。 */
    @Transactional(rollbackFor = Exception.class)
    public void removeExam(Long id) {
        throw ContractProblemException.conflict("conflict", "公共事项由运维管理，请使用管理端接口");
    }
}
