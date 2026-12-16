package cn.jualn.miniapp.module.timeline.service;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.eventcontent.service.EventTimePolicy;
import cn.jualn.miniapp.module.timeline.entity.Timeline;
import cn.jualn.miniapp.module.timeline.model.TimelineSemantic;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Identity resolution and validation for one target, in the owner's submission order. */
final class TimelineReplacement {
    private final List<Timeline> existing;
    private final Set<Long> retained = new HashSet<>();

    TimelineReplacement(List<Timeline> existing) {
        this.existing = existing;
    }

    /** Resolve id, canonical key, or an unambiguous legacy label. Only legacy input inherits missing facts. */
    boolean prepareForUpdate(Timeline node) {
        Timeline previous = null;
        boolean canonical = node.getNodeKey() != null;
        if (node.getId() != null) {
            previous = existing.stream().filter(t -> node.getId().equals(t.getId())).findFirst()
                    .orElseThrow(() -> ContractProblemException.badRequest("时间线ID不属于当前事项"));
        } else if (canonical) {
            previous = existing.stream().filter(t -> node.getNodeKey().equals(t.getNodeKey())).findFirst().orElse(null);
        } else {
            List<Timeline> matches = existing.stream().filter(t -> Objects.equals(t.getLabel(), node.getLabel()))
                    .filter(t -> !retained.contains(t.getId())).toList();
            if (matches.size() == 1) previous = matches.get(0);
        }
        if (previous != null) {
            node.setId(previous.getId());
            if (!retained.add(previous.getId())) throw ContractProblemException.badRequest("时间线ID重复");
            if (!canonical) {
                if (node.getNodeType() == null) node.setNodeType(previous.getNodeType());
                if (node.getNodeKey() == null) node.setNodeKey(previous.getNodeKey());
                if (node.getLocation() == null) node.setLocation(previous.getLocation());
                if (node.getTimeDescription() == null) node.setTimeDescription(previous.getTimeDescription());
                if (node.getStartPrecision() == null && Objects.equals(node.getStartTime(), previous.getStartTime()))
                    node.setStartPrecision(previous.getStartPrecision());
                if (node.getEndPrecision() == null && Objects.equals(node.getEndTime(), previous.getEndTime()))
                    node.setEndPrecision(previous.getEndPrecision());
            }
        }
        validateNode(node, canonical);
        return previous != null;
    }

    List<Long> removedIds() {
        return existing.stream().map(Timeline::getId).filter(id -> !retained.contains(id)).toList();
    }

    private void validateNode(Timeline node, boolean canonical) {
        if (node.getLabel() == null || node.getLabel().isBlank() || node.getLabel().length() > 120)
            throw ContractProblemException.badRequest("时间线名称不能为空或超过120字");
        if (node.getNodeType() == null) node.setNodeType(canonical ? TimelineSemantic.OTHER.name() : "CUSTOM");
        if (canonical) {
            TimelineSemantic semantic;
            try {
                semantic = TimelineSemantic.requireKnown(node.getNodeType());
            } catch (IllegalArgumentException exception) {
                throw ContractProblemException.badRequest("时间线业务语义不合法");
            }
            if (!semantic.supports(TargetType.fromCode(node.getTargetType()))) {
                throw ContractProblemException.badRequest("时间线业务语义与主体类型不匹配");
            }
            node.setNodeType(semantic.name());
        } else if (!node.getNodeType().matches("[A-Z][A-Z0-9_]{0,31}")) {
            throw ContractProblemException.badRequest("时间线类型不合法");
        }
        if (node.getLocation() != null && node.getLocation().length() > 300)
            throw ContractProblemException.badRequest("时间线地点过长");
        if (node.getDescription() != null && node.getDescription().length() > 2000)
            throw ContractProblemException.badRequest("时间线说明过长");
        if (node.getTimeDescription() != null && node.getTimeDescription().length() > 500)
            throw ContractProblemException.badRequest("时间说明过长");
        if (node.getSortOrder() == null || node.getSortOrder() < 0 || node.getSortOrder() > 65535)
            throw ContractProblemException.badRequest("排序值不合法");
        node.setStartPrecision(precision(node.getStartTime(), node.getStartPrecision()));
        node.setEndPrecision(precision(node.getEndTime(), node.getEndPrecision()));
        EventTimePolicy.range(node.getStartTime(), node.getEndTime(), node.getEndPrecision());
    }

    private Integer precision(java.time.LocalDateTime time, Integer precision) {
        int value = precision == null ? (time == null ? 0 : 2) : precision;
        if (value < 0 || value > 2 || (time == null && value != 0))
            throw ContractProblemException.badRequest("时间与精度不匹配");
        if (time != null && value == 1 && !time.toLocalTime().equals(java.time.LocalTime.MIDNIGHT))
            throw ContractProblemException.badRequest("日期精度请提交当天零点");
        return value;
    }
}
