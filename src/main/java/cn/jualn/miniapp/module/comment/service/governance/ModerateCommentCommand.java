package cn.jualn.miniapp.module.comment.service.governance;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ModerateCommentCommand {

    private Long operatorId;
    private Long commentId;
    private String reason;
}
