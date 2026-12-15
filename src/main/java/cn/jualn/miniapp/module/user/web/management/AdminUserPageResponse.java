package cn.jualn.miniapp.module.user.web.management;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AdminUserPageResponse {

    private List<AdminUserListResponse> items;
    private AdminUserSummaryResponse summary;
    private Boolean hasMore;
    private String nextCursor;
    private Integer pageSize;
}
