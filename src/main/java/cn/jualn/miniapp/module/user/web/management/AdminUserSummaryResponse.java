package cn.jualn.miniapp.module.user.web.management;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminUserSummaryResponse {

    /** 不含已注销用户。 */
    private Long total;
    private Long active;
    private Long muted;
    private Long banned;
    private Long administrators;
    private Long deactivated;
}
