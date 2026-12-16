package cn.jualn.miniapp.module.activity.mapper;

import lombok.Data;

/** Activity-owned persisted view-count projection. */
@Data
public class ActivityViewCountRow {
    private Long targetId;
    private Integer count;
}
