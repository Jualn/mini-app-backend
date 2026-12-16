package cn.jualn.miniapp.module.interact.mapper;

import lombok.Data;

@Data
public class LikeCountRow {
    private Long targetId;
    private Integer count;
}
