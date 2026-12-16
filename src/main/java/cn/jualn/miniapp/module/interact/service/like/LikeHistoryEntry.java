package cn.jualn.miniapp.module.interact.service.like;

import lombok.Builder;
import lombok.Value;

/** 个人点赞历史中的一项；id 是用于翻页的点赞记录 ID，不是目标 ID。 */
@Value
@Builder
public class LikeHistoryEntry {
    Long id;
    Long targetId;
}
