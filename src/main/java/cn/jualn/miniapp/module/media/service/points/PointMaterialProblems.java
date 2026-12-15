package cn.jualn.miniapp.module.media.service.points;

import cn.jualn.miniapp.common.exception.ContractProblemException;

/**
 * The canonical private-material errors belong to this owner, without a dependency on Points orchestration.
 */
final class PointMaterialProblems {
    private PointMaterialProblems() {
    }

    static ContractProblemException missing() {
        return ContractProblemException.notFound("Resource not found");
    }

    static ContractProblemException conflict(String suffix) {
        return ContractProblemException.conflict("points-" + suffix, "Points operation conflicts with current facts");
    }

    static ContractProblemException invalid(String field) {
        return ContractProblemException.validation(new ContractProblemException.Violation("body", "/" + field, "INVALID_VALUE", "Invalid Points value"));
    }

    static ContractProblemException invalidParameter(String location, String field) {
        return ContractProblemException.validation(new ContractProblemException.Violation(location, field, "INVALID_VALUE", "Invalid Points parameter"));
    }
}
