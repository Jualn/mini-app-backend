package cn.jualn.miniapp.module.timeline.converter;

import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.bo.TimelineItemBO;
import cn.jualn.miniapp.module.timeline.bo.TimelineSaveBO;
import cn.jualn.miniapp.module.timeline.entity.Timeline;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;
import java.util.stream.Collectors;

import cn.jualn.miniapp.common.mapper.EnumConverter;

@Mapper(componentModel = "spring", uses = EnumConverter.class)
public interface TimelineConverter {

    TimelineFactBO toFactBO(Timeline entity);

    List<TimelineFactBO> toFactBOList(List<Timeline> entity);

    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Timeline toTimeline(TimelineItemBO item, Integer targetType, Long targetId);

    // Integer<->Enum mappings delegated to EnumConverter

    default List<Timeline> toTimelineList(TimelineSaveBO saveBO){
        if (saveBO == null || saveBO.getTimelines() == null) {
            return null;
        }
        List<Timeline> entities = saveBO.getTimelines().stream()
                .map(item -> toTimeline(item, saveBO.getTargetType().getCode(), saveBO.getTargetId()))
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
