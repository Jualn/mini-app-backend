package cn.jualn.miniapp.module.activity.model.management;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminActivityQuery {
    private boolean deleted;
    private String ownerOrganizationId;
    private String participationCategory;


    private String keyword;
    private Integer publishStatus;
    private Integer lifecycleStatus;
    private String sort;
    private Integer page;
    private Integer pageSize;
}
