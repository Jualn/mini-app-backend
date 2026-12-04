package cn.jualn.miniapp.module.article.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;

import java.util.List;

/**
 * Checks immutable candidates outside the article database transaction.
 */
public interface ArticleSafetyChecks {
    void text(long authenticatedAccountId, String content);

    void media(long authenticatedAccountId, long articleId, List<MediaAttachmentBO> attachments);

    static ContractProblemException unavailable() {
        return unavailable("Content safety checks are unavailable; no content was published");
    }

    static ContractProblemException unavailable(String detail) {
        return new ContractProblemException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/content-safety-check-unavailable", detail);
    }
}
