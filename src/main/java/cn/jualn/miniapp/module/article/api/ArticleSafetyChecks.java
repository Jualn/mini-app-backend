package cn.jualn.miniapp.module.article.api;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Checks immutable candidates outside the article database transaction.
 */
public interface ArticleSafetyChecks {
    void text(long authenticatedAccountId, String content);

    void media(long authenticatedAccountId, long articleId, List<AttachmentMetadata> attachments);

    static ContractProblemException unavailable() {
        return new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/content-safety-check-unavailable", "Content safety checks are unavailable; no content was published");
    }

    static ContractProblemException unavailable(Reason reason, String detail) {
        return ContractProblemException.articleSafetyUnavailable(reason.wireValue, detail);
    }

    enum Reason {
        TEXT_IDENTITY_REQUIRED("text-identity-required"),
        TEXT_IDENTITY_UNAVAILABLE("text-identity-unavailable"),
        TEXT_PROVIDER_UNAVAILABLE("text-provider-unavailable"),
        TEXT_REVIEW_REQUIRED("text-review-required"),
        TEXT_RESULT_UNAVAILABLE("text-result-unavailable"),
        IMAGE_NOT_VERIFIED("image-not-verified"),
        IMAGE_SUBMISSION_UNAVAILABLE("image-submission-unavailable"),
        IMAGE_STATUS_UNAVAILABLE("image-status-unavailable"),
        IMAGE_ACCEPTANCE_PENDING("image-acceptance-pending"),
        IMAGE_RESULT_PENDING("image-result-pending"),
        IMAGE_WAIT_INTERRUPTED("image-wait-interrupted"),
        VIDEO_NOT_VERIFIED("video-not-verified"),
        VIDEO_METADATA_UNAVAILABLE("video-metadata-unavailable"),
        VIDEO_DURATION_EXCEEDED("video-duration-exceeded"),
        VIDEO_REVIEW_PENDING("video-review-pending"),
        VIDEO_REVIEW_REQUIRED("video-review-required"),
        VIDEO_REVIEW_UNAVAILABLE("video-review-unavailable");

        private final String wireValue;

        Reason(String wireValue) {
            this.wireValue = wireValue;
        }

        public String wireValue() {
            return wireValue;
        }
    }
}
