package cn.jualn.miniapp.module.user.service.management;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminUserQuery {

    private String managementKind;
    private String dutyCode;
    private String keyword;
    private Integer status;
    private Boolean deactivated;
    private String sort;
    private String cursor;
    private Integer pageSize;
}
