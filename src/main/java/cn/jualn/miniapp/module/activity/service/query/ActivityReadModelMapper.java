package cn.jualn.miniapp.module.activity.service.query;

import cn.jualn.miniapp.common.mapper.EnumConverter;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.model.query.ActivityDetail;
import cn.jualn.miniapp.module.activity.model.query.ActivityListItem;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import java.util.List;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE,
        uses = {EnumConverter.class, ActivityEnumMappings.class})
public interface ActivityReadModelMapper {
    @Mapping(target = "author", ignore = true)
    @Mapping(target = "attachmentItems", ignore = true)
    @Mapping(target = "timelineItems", ignore = true)
    @Mapping(target = "activityPhase", ignore = true)
    @Mapping(target = "registrationStatus", ignore = true)
    @Mapping(target = "sections", ignore = true)
    @Mapping(target = "actions", ignore = true)
    @Mapping(target = "liked", ignore = true)
    @Mapping(target = "enrolled", ignore = true)
    @Mapping(target = "contacts", ignore = true)
    @Mapping(target = "registrationForm", ignore = true)
    @Mapping(target = "participationState", ignore = true)
    @Mapping(target = "submittedCount", ignore = true)
    @Mapping(target = "evaluatedAt", ignore = true)
    @Mapping(target = "cardTimeline", ignore = true)
    ActivityDetail toDetail(Activity activity);


    @Mapping(target = "participationState", ignore = true)
    @Mapping(target = "submittedCount", ignore = true)
    @Mapping(target = "evaluatedAt", ignore = true)
    @Mapping(target = "coverAttachment", ignore = true)
    @Mapping(target = "cardTimeline", ignore = true)
    ActivityListItem toListItem(Activity activity);

    List<ActivityListItem> toListItems(List<Activity> activities);
}
