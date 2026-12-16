package cn.jualn.miniapp.module.content.service.governance;

import cn.jualn.miniapp.module.content.model.AdminContentType;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class ModerateContentCommand {
    private Long operatorId;
    private AdminContentType type;
    private Long contentId;
    private AdminContentAction action;
    private String reason;
}
