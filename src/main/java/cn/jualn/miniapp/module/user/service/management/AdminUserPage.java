package cn.jualn.miniapp.module.user.service.management;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AdminUserPage {

    private List<AdminUserListItem> items;
    private AdminUserSummary summary;
    private Boolean hasMore;
    private String nextCursor;
    private Integer pageSize;
}
