package cn.jualn.miniapp.module.user.service.management;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminUserSummary {

    private Long total;
    private Long active;
    private Long muted;
    private Long banned;
    private Long administrators;
    private Long deactivated;
}
