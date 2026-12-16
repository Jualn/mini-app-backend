package cn.jualn.miniapp.module.points.model;

import cn.jualn.miniapp.common.exception.ContractProblemException;

/** Service and program contract errors; distinct from the legacy integer ledger problem vocabulary. */
public final class ServiceHoursProblems {
    private ServiceHoursProblems() {}

    public static ContractProblemException missing() {
        return ContractProblemException.notFound("服务资源不存在");
    }

    public static ContractProblemException denied() {
        return ContractProblemException.forbidden("当前身份无权执行服务操作");
    }

    public static ContractProblemException invalid(String field) {
        return ContractProblemException.validation(
                new ContractProblemException.Violation("body", "/" + field, "INVALID_VALUE", "服务请求参数不合法"));
    }

    public static ContractProblemException state(String reason) {
        return ContractProblemException.conflict("service-state-conflict", reason);
    }

    public static ContractProblemException stale() {
        return ContractProblemException.conflict("service-stale-version", "服务记录版本已变化");
    }

    public static ContractProblemException duplicate() {
        return ContractProblemException.conflict("service-duplicate-record", "已存在同一服务记录或待核对的重复记录");
    }
}
