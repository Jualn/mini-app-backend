package cn.jualn.miniapp.module.activity.model.management;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AdminActivityPage {

    private List<AdminActivityListItem> items;
    private Integer page;
    private Integer pageSize;
    private Long totalItems;
}
