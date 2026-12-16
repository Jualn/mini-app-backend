package cn.jualn.miniapp.module.post.mapper;

import lombok.Data;

/** Post-owned persisted view-count projection. */
@Data
public class PostViewCountRow {
    private Long targetId;
    private Integer count;
}
