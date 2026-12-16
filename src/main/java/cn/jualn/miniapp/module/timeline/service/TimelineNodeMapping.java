package cn.jualn.miniapp.module.timeline.service;

import cn.jualn.miniapp.common.mapper.EnumConverter;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft;
import cn.jualn.miniapp.module.timeline.entity.Timeline;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring", uses = EnumConverter.class)
public interface TimelineNodeMapping {

    TimelineFactBO toFactBO(Timeline entity);

    List<TimelineFactBO> toFactBOList(List<Timeline> entity);

    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Timeline toTimeline(TimelineNodeDraft item, Integer targetType, Long targetId);

    // Integer<->Enum mappings delegated to EnumConverter

    default List<Timeline> toTimelineList(ReplaceTimelineCommand command) {
        if (command == null || command.getTimelines() == null) {
            return null;
        }
        List<Timeline> entities = command.getTimelines().stream()
                .map(item -> toTimeline(item, command.getTargetType().getCode(), command.getTargetId()))
                .collect(Collectors.toList());

        // 如果order为空，按照入参顺序设置
        for (int i = 0; i < entities.size(); i++) {
            Timeline timeline = entities.get(i);
            if (timeline.getSortOrder() == null) {
                timeline.setSortOrder(i + 1);  // 设置order，从1开始
            }
        }

        return entities;
    }
}
