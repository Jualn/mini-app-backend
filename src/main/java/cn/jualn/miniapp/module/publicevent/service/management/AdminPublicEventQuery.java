package cn.jualn.miniapp.module.publicevent.service.management;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminPublicEventQuery {
    private String keyword;
    private Integer publishStatus;
    private Integer lifecycleStatus;
    private String sort;
    private Integer page;
    private Integer pageSize;
}
