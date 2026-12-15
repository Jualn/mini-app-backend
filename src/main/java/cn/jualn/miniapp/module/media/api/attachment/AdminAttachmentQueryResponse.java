package cn.jualn.miniapp.module.media.api.attachment;

import cn.jualn.miniapp.common.web.AdminQuery;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public final class AdminAttachmentQueryResponse {
    private AdminAttachmentQueryResponse() {}
    public record Batch(Instant evaluatedAt, List<Item> items) {}
    public record Projection(List<Item> items) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Item(String attachmentId, String status, AttachmentResponse attachment, AdminQuery.Problem problem) {}
}
