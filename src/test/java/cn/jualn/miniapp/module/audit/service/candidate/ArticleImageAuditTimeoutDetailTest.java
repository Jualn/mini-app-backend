package cn.jualn.miniapp.module.audit.service.candidate;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ArticleImageAuditTimeoutDetailTest {
    @Test
    void distinguishesMissingAcceptanceFromWaitingForAResult() {
        assertProblem("image-acceptance-pending",
                "The image safety check timed out. Images without a recorded WeChat acknowledgement: 3.",
                ArticleSafetyCheckService.imageTimeoutProblem(3, 3));
        assertProblem("image-result-pending",
                "The image safety check timed out. Images acknowledged by WeChat and still awaiting a passing decision: 2.",
                ArticleSafetyCheckService.imageTimeoutProblem(2, 0));
        assertProblem("image-acceptance-pending",
                "The image safety check timed out. Images still awaiting a passing decision: 3. Of these, images without a recorded WeChat acknowledgement: 1.",
                ArticleSafetyCheckService.imageTimeoutProblem(3, 1));
    }

    private void assertProblem(String reason, String detail, ContractProblemException problem) {
        assertEquals(503, problem.getStatus().value());
        assertEquals("/problems/content-safety-check-unavailable", problem.getType());
        assertEquals(reason, problem.getSafetyCheckReason());
        assertEquals(detail, problem.getMessage());
    }
}
