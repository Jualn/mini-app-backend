package cn.jualn.miniapp.module.publicevent.service;

import cn.jualn.miniapp.module.publicevent.bo.AdminPublicEventSaveBO;
import cn.jualn.miniapp.module.publicevent.bo.PublicEventDetailBO;
import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/** Persistence projection only; HTTP types belong to the resource converters. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = org.mapstruct.ReportingPolicy.IGNORE)
public interface PublicEventProjection {
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target="title", source="title")
    @Mapping(target="summary", source="summary")
    @Mapping(target="eventType", source="eventType")
    @Mapping(target="sourceName", source="sourceName")
    @Mapping(target="sourceUrl", source="sourceUrl")
    @Mapping(target="officialUrl", source="officialUrl")
    @Mapping(target="coverAttachmentId", source="coverAttachmentId")
    @Mapping(target="contactsJson", source="contactsJson")
    PublicEvent toOperationsEntity(AdminPublicEventSaveBO command);

    @Mapping(target = "attachmentItems", ignore = true)
    @Mapping(target = "timelineItems", ignore = true)
    @Mapping(target = "cardTimeline", ignore = true)
    List<PublicEventDetailBO> toDetailList(List<PublicEvent> list);

    @Mapping(target="liked", ignore=true)
    @Mapping(target="subscribed", ignore=true)
    @Mapping(target = "author", ignore = true)
    @Mapping(target = "attachmentItems", ignore = true)
    @Mapping(target = "timelineItems", ignore = true)
    @Mapping(target = "sections", ignore = true)
    @Mapping(target = "actions", ignore = true)
    @Mapping(target = "contacts", ignore = true)
    @Mapping(target = "cardTimeline", ignore = true)
    PublicEventDetailBO toDetailBO(PublicEvent examInfo);
}
