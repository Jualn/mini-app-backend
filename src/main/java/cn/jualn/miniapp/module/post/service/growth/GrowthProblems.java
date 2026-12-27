package cn.jualn.miniapp.module.post.service.growth;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.springframework.http.HttpStatus;

public final class GrowthProblems {
    private GrowthProblems() {}
    public enum SourceFailure {
        SOURCE_INTEGRITY, BINDING_UNTRUSTED, ADMIN_BINDING_UNCONFIRMED,
        PROFILE_MISSING, PROFILE_INACTIVE, PERSON_INTEGRITY,
        TARGET_NAMESPACE_MISSING, TARGET_LINK_INCOMPLETE, TARGET_MISSING, REPORT_LINK_MISMATCH,
        PERSON_LOOKUP, CONTEXT_LOOKUP, MEMBERSHIPS_LOOKUP, MEMBER_LOOKUP, ACTIVE_BRANCHES_LOOKUP,
        AUTHORITY_GUARD, RECORD_TRANSACTION, LINK_LOOKUP, TARGET_LOOKUP, ROOT_LOOKUP
    }

    public static ContractProblemException source(SourceFailure reason) {
        return ContractProblemException.growthSourceUnavailable(reason, null);
    }

    public static ContractProblemException source(SourceFailure reason, org.springframework.dao.DataAccessException cause) {
        return ContractProblemException.growthSourceUnavailable(reason, cause);
    }

    public static ContractProblemException media() { return problem(HttpStatus.SERVICE_UNAVAILABLE,"growth-media-unavailable"); }
    public static ContractProblemException missing() { return problem(HttpStatus.NOT_FOUND,"growth-record-not-found"); }
    public static ContractProblemException forbidden() { return problem(HttpStatus.FORBIDDEN,"growth-publishing-forbidden"); }
    public static ContractProblemException problem(HttpStatus status,String code) { return new ContractProblemException(status,"/problems/"+code,"Growth record operation unavailable"); }
}
