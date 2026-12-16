package cn.jualn.miniapp.module.timeline.service;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft;
import cn.jualn.miniapp.module.timeline.entity.Timeline;
import cn.jualn.miniapp.module.timeline.mapper.TimelineMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * 主体用例负责授权、版本与派生数据；本服务按主体读写时间线事实。
 */
@Service
@RequiredArgsConstructor
public class TimelineService {

    private static final Set<TargetType> SUPPORTED_TARGET_TYPES = Set.of(
            TargetType.ACTIVITY,
            TargetType.EXAM
    );

    private final TimelineMapper timelineMapper;
    private final TimelineNodeMapping nodeMapping;
    private final SubjectExistenceService targetValidator;

    @Transactional(rollbackFor = Exception.class)
    public void replaceTimelines(ReplaceTimelineCommand command) {
        if (command == null) {
            throw ContractProblemException.badRequest("saveDTO 不能为空");
        }
        TargetType targetType = command.getTargetType();
        Long targetId = command.getTargetId();
        List<TimelineNodeDraft> requestList = command.getTimelines() == null
                ? List.of()
                : command.getTimelines();

        assertTargetType(targetType);
        if (targetId == null) {
            throw ContractProblemException.badRequest("targetId 不能为空");
        }
        targetValidator.assertExists(targetType, targetId);

        LambdaQueryWrapper<Timeline> wrapper = Wrappers.lambdaQuery(Timeline.class)
                .eq(Timeline::getTargetType, targetType.getCode())
                .eq(Timeline::getTargetId, targetId);
        List<Timeline> existing = timelineMapper.selectList(wrapper);
        if (requestList.size() > 100) throw ContractProblemException.badRequest("时间线最多100项");
        List<Timeline> timelines = nodeMapping.toTimelineList(command);
        TimelineReplacement replacement = new TimelineReplacement(existing);
        for (Timeline node : timelines) {
            if (!replacement.prepareForUpdate(node)) {
                if (node.getNodeKey() == null || node.getNodeKey().isBlank()) node.setNodeKey("legacy-" + java.util.UUID.randomUUID());
                if (timelineMapper.insert(node) != 1) throw ContractProblemException.conflict("conflict","时间线操作失败");
            } else {
                int updated = timelineMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Timeline>()
                        .set(Timeline::getLabel, node.getLabel()).set(Timeline::getDescription, node.getDescription())
                        .set(Timeline::getStartTime, node.getStartTime()).set(Timeline::getEndTime, node.getEndTime())
                        .set(Timeline::getNodeType, node.getNodeType()).set(Timeline::getLocation, node.getLocation())
                        .set(Timeline::getNodeKey, node.getNodeKey())
                        .set(Timeline::getStartPrecision, node.getStartPrecision()).set(Timeline::getEndPrecision, node.getEndPrecision())
                        .set(Timeline::getTimeDescription, node.getTimeDescription()).set(Timeline::getSortOrder, node.getSortOrder())
                        .eq(Timeline::getId, node.getId()).eq(Timeline::getTargetType, targetType.getCode()).eq(Timeline::getTargetId, targetId));
                if (updated != 1) throw ContractProblemException.conflict("conflict","时间线操作失败");
            }
        }
        List<Long> removed = replacement.removedIds();
        if (!removed.isEmpty()) timelineMapper.delete(new LambdaQueryWrapper<Timeline>()
                .eq(Timeline::getTargetType, targetType.getCode()).eq(Timeline::getTargetId, targetId).in(Timeline::getId, removed));
    }

    public List<TimelineFactBO> listTimelinesByTarget(TargetType targetType, Long targetId) {
        assertTargetType(targetType);
        targetValidator.assertExists(targetType, targetId);

        LambdaQueryWrapper<Timeline> wrapper = Wrappers.lambdaQuery(Timeline.class)
                .eq(Timeline::getTargetType, targetType.getCode())
                .eq(Timeline::getTargetId, targetId)
                .orderByAsc(Timeline::getSortOrder)
                .orderByAsc(Timeline::getId);

        List<Timeline> timelines = timelineMapper.selectList(wrapper);

        return nodeMapping.toFactBOList(timelines);
    }

    public Map<Long, List<TimelineFactBO>> listTimelinesByTargets(TargetType targetType, List<Long> targetIds) {
        assertTargetType(targetType);
        if (targetIds == null || targetIds.isEmpty()) return Map.of();
        List<Timeline> timelines = timelineMapper.selectList(Wrappers.lambdaQuery(Timeline.class)
                .eq(Timeline::getTargetType, targetType.getCode()).in(Timeline::getTargetId, targetIds)
                .orderByAsc(Timeline::getTargetId).orderByAsc(Timeline::getSortOrder).orderByAsc(Timeline::getId));
        Map<Long, List<TimelineFactBO>> result = new LinkedHashMap<>();
        for (Timeline timeline : timelines) {
            result.computeIfAbsent(timeline.getTargetId(), ignored -> new java.util.ArrayList<>())
                    .add(nodeMapping.toFactBO(timeline));
        }
        return result;
    }

    private void assertTargetType(TargetType targetType) {
        if (!SUPPORTED_TARGET_TYPES.contains(targetType)) {
            throw ContractProblemException.badRequest("不支持的目标类型: " + targetType);
        }
    }
}
