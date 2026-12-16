package cn.jualn.miniapp.module.article.service.management;

import cn.jualn.miniapp.module.article.model.ArticleSource;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/** Omitted source preserves an existing attribution; an explicitly present null clears it. */
public record SaveArticleCommand(String title, String summary, Long categoryId, Long publisherId,
        Long coverAttachmentId, JsonNode body, Boolean commentsEnabled, String publisherOrgId,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Long> attachmentIds,
        @JsonInclude(JsonInclude.Include.NON_NULL) ArticleSource source,
        @JsonIgnore boolean sourcePresent) {
    public SaveArticleCommand(String title, String summary, Long categoryId, Long publisherId,
            Long coverAttachmentId, JsonNode body, Boolean commentsEnabled, String publisherOrgId) {
        this(title, summary, categoryId, publisherId, coverAttachmentId, body, commentsEnabled, publisherOrgId,
                null, null, false);
    }

    public SaveArticleCommand(String title, String summary, Long categoryId, Long publisherId,
            Long coverAttachmentId, JsonNode body, Boolean commentsEnabled) {
        this(title, summary, categoryId, publisherId, coverAttachmentId, body, commentsEnabled, null);
    }

    public SaveArticleCommand {
        if (body != null) body = body.deepCopy();
        if (attachmentIds != null) attachmentIds = List.copyOf(attachmentIds);
    }

    @Override public JsonNode body() { return body == null ? null : body.deepCopy(); }
}
