package cn.jualn.miniapp.module.media.service.inspection;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import java.util.List;
import org.springframework.http.HttpStatus;

/** Private COS transport uses these legacy problem types; LearningTask translates at its own boundary. */
public final class PrivateMaterialFailure {
    private PrivateMaterialFailure() {}

    public enum Dependency {PRIVATE_MEDIA, CONTENT_SAFETY, BUSINESS_ELIGIBILITY}

    public static ContractProblemException unavailable(Dependency dependency) {
        return new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE, "/problems/points-dependency-unavailable", dependency.name());
    }

    public static ContractProblemException invalidReference(String field) {
        return new ContractProblemException(HttpStatus.BAD_REQUEST, "/problems/points-file-unavailable", "Proof material is unavailable", List.of(new ContractProblemException.Violation("body", "/" + field, "INVALID_REFERENCE", "Proof material is unavailable")));
    }
}
