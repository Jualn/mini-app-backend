package cn.jualn.miniapp.module.publicevent.service.query;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 公开事项筛选；游标中绑定排序与筛选指纹。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicEventListQuery {

    private String cursor;
    private Integer pageSize;
    private Integer eventType;
    private Integer lifecycleStatus;
    private String keyword;
}
