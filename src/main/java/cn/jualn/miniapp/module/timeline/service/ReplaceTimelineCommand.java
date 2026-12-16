package cn.jualn.miniapp.module.timeline.service;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 由主体用例提交的目标时间线全量替换命令。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReplaceTimelineCommand {

    private TargetType targetType;
    private Long targetId;
    private List<TimelineNodeDraft> timelines;
}
