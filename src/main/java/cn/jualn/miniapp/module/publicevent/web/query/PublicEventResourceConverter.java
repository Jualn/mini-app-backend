package cn.jualn.miniapp.module.publicevent.web.query;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction;
import cn.jualn.miniapp.module.eventcontent.model.EventContentSection;
import cn.jualn.miniapp.module.media.api.attachment.AttachmentConverter;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.model.PublicEventSummary;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventListQuery;
import cn.jualn.miniapp.module.publicevent.service.subscription.SubscriptionState;
import cn.jualn.miniapp.module.publicevent.web.PublicEventDetailResponse;
import cn.jualn.miniapp.module.publicevent.web.PublicEventSummaryResponse;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import cn.jualn.miniapp.module.timeline.api.schedule.TimelineScheduleConverter;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class PublicEventResourceConverter {

    public PublicEventListQuery query(String cursor, int pageSize, String query, String sort,
            String type, String lifecycleStatus) {
        if (!"-publishedAt".equals(sort)) {
            throw ContractProblemException.badRequest("sort only supports -publishedAt");
        }
        var result = new PublicEventListQuery();
        result.setCursor(cursor);
        result.setPageSize(pageSize);
        result.setKeyword(query);
        result.setEventType(type == null ? null : switch (type) {
            case "OTHER" -> 0;
            case "EXAM" -> 1;
            case "COMPETITION" -> 2;
            case "CERTIFICATION" -> 3;
            default -> throw ContractProblemException.badRequest("invalid type");
        });
        result.setLifecycleStatus(lifecycleStatus == null ? null : switch (lifecycleStatus) {
            case "ACTIVE" -> 0;
            case "ENDED" -> 1;
            case "CANCELLED" -> 2;
            default -> throw ContractProblemException.badRequest("invalid lifecycleStatus");
        });
        return result;
    }

    public PublicEventSummaryResponse summary(PublicEventSummary value) {
        var result = new PublicEventSummaryResponse();
        summary(value, result);
        return result;
    }

    private void summary(PublicEventSummary value, PublicEventSummaryResponse result) {
        result.setPublicEventId(value.getId().toString());
        result.setTitle(value.getTitle());
        result.setSummary(value.getSummary());
        result.setType(switch (Objects.requireNonNull(value.getEventType(), "public event type")) {
            case 0 -> "OTHER";
            case 1 -> "EXAM";
            case 2 -> "COMPETITION";
            case 3 -> "CERTIFICATION";
            default -> throw new IllegalStateException("Unsupported public event type");
        });
        result.setSourceName(value.getSourceName());
        result.setSourceUrl(value.getSourceUrl());
        result.setOfficialUrl(value.getOfficialUrl());
        result.setPublishStatus(publication(value.getPublishStatus()));
        result.setLifecycleStatus(lifecycle(value.getLifecycleStatus()));
        if (value.getCardTimeline() != null) result.setCardTimeline(timeline(value.getCardTimeline()));
    }

    public PublicEventDetailResponse detail(PublicEventDetail value) {
        var result = new PublicEventDetailResponse();
        summary(PublicEventSummary.builder().id(value.getId()).title(value.getTitle()).summary(value.getSummary())
                .eventType(value.getEventType()).sourceName(value.getSourceName()).sourceUrl(value.getSourceUrl())
                .officialUrl(value.getOfficialUrl()).publishStatus(value.getPublishStatus())
                .lifecycleStatus(value.getLifecycleStatus()).cardTimeline(value.getCardTimeline()).build(), result);
        result.setTimeline(value.getTimelineItems().stream()
                .sorted(Comparator.comparing(TimelineFact::getSortOrder)
                        .thenComparing(TimelineFact::getNodeKey)).map(this::timeline).toList());
        result.setSections(value.getSections().stream()
                .sorted(Comparator.comparing(EventContentSection::getSortOrder)
                        .thenComparing(EventContentSection::getSectionKey)).map(item -> new PublicEventDetailResponse.Section(
                Objects.requireNonNull(item.getSectionKey(), "section key"), item.getTitle(), item.getContent(),
                Integer.valueOf(1).equals(item.getContentFormat()) ? "MARKDOWN" : "PLAIN_TEXT", item.getSortOrder())).toList());
        result.setActions(value.getActions().stream()
                .sorted(Comparator.comparing(EventParticipationAction::getSortOrder)
                        .thenComparing(EventParticipationAction::getActionKey)).map(item -> new PublicEventDetailResponse.Action(
                Objects.requireNonNull(item.getActionKey(), "action key"), actionType(item.getActionType()),
                item.getLabel(), item.getDescription(), item.getTargetValue(),
                item.getAttachmentId() == null ? null : item.getAttachmentId().toString(), item.getSortOrder())).toList());
        result.setContacts(value.getContacts().stream().map(item -> new PublicEventDetailResponse.Contact(
                item.contactKey(), item.name(), item.contact(), item.remark())).toList());
        result.setAttachments(value.getAttachmentItems().stream().map(this::attachment).toList());
        value.getAttachmentItems().stream().filter(item -> item.getId().equals(value.getCoverAttachmentId()))
                .findFirst().ifPresent(item -> result.setCover(attachment(item)));
        return result;
    }

    public PublicEventSubscriptionResponse subscription(SubscriptionState value) {
        return new PublicEventSubscriptionResponse(value.subscribed(), time(value.subscribedAt()));
    }

    private PublicEventSummaryResponse.Attachment attachment(AttachmentMetadata value) {
        var resource=new AttachmentConverter().toVO(value);
        return new PublicEventSummaryResponse.Attachment(resource.attachmentId(),resource.kind(),resource.name(),resource.url(),
                resource.retention(),resource.expiresAt());
    }

    private PublicEventDetailResponse.TimelineNode timeline(TimelineFact item) {
        return new PublicEventDetailResponse.TimelineNode(
                Objects.requireNonNull(item.getNodeKey(), "timeline key"), timelineType(item.getNodeType()),
                item.getLabel(), item.getDescription(), TimelineScheduleConverter.view(item), item.getLocation(), item.getSortOrder());
    }

    private String publication(Integer value) {
        return switch (Objects.requireNonNull(value, "publication")) {
            case 0 -> "DRAFT";
            case 1 -> "PUBLISHED";
            case 2 -> "UNPUBLISHED";
            default -> throw new IllegalStateException("Unsupported publication");
        };
    }
    private String lifecycle(Integer value) {
        return switch (Objects.requireNonNull(value, "lifecycle")) {
            case 0 -> "ACTIVE";
            case 1 -> "ENDED";
            case 2 -> "CANCELLED";
            default -> throw new IllegalStateException("Unsupported lifecycle");
        };
    }
    private String timelineType(String value) {
        String normalized = Objects.requireNonNull(value, "timeline type").toUpperCase(Locale.ROOT);
        return Set.of("REGISTRATION_START", "REGISTRATION_END", "MATERIAL_SUBMISSION", "PRELIMINARY",
                "SEMIFINAL", "FINAL", "EXAM", "RESULT", "CERTIFICATE_COLLECTION", "ADMISSION_TICKET")
                .contains(normalized) ? normalized : "OTHER";
    }
    private String actionType(Integer value) {
        return switch (Objects.requireNonNull(value, "action type")) {
            case 1 -> "OFFICIAL_SITE";
            case 2 -> "JOIN_GROUP";
            case 3 -> "EMAIL_SUBMISSION";
            case 4 -> "OFFICIAL_NOTICE";
            case 5 -> "VIEW_ATTACHMENT";
            case 6 -> "DOWNLOAD";
            case 7 -> "EXTERNAL_REGISTRATION";
            case 8 -> "OTHER";
            default -> throw new IllegalStateException("Unsupported action type");
        };
    }
    private OffsetDateTime time(LocalDateTime value) {
        return value == null ? null : value.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime();
    }
}
