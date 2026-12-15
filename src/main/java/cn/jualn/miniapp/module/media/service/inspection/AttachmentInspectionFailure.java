package cn.jualn.miniapp.module.media.service.inspection;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;

/** Preserve the original retry contract across snapshot inspection and attachment registration. */
@Slf4j
public final class AttachmentInspectionFailure {
    private AttachmentInspectionFailure() {}

    public static ContractProblemException unavailable(Throwable cause) {
        String category = cause instanceof DataAccessException || cause instanceof TransactionException
                ? "database" : cause instanceof ContractProblemException ? "remote" : "internal";
        log.warn("result=failure errorCategory={} exceptionType={}", category, cause.getClass().getSimpleName());
        var problem = unavailable();
        problem.initCause(cause);
        return problem;
    }

    public static ContractProblemException unavailable() {
        return ContractProblemException.serviceUnavailable("Media dependency is unavailable; retry the same registration intent");
    }
}
