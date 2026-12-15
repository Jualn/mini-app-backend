package cn.jualn.miniapp.module.post.api;

import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.post.model.PostStatus;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PostSearchDocument {
    private Long id;

    /**
     * 目前用不上，title无实际作用
     */
    private String title;

    private String content;

    private PostStatus status;

    private AuditStatus auditStatus;

    private LocalDateTime publishedAt;
}
