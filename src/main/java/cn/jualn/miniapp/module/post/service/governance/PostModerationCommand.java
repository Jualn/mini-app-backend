package cn.jualn.miniapp.module.post.service.governance;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PostModerationCommand {

    private Long operatorId;
    private Long postId;
    private String reason;
}
