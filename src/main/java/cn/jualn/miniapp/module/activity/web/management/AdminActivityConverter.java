package cn.jualn.miniapp.module.activity.web.management;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.activity.model.ActivityCategory;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityDetail;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityListItem;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityPage;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityQuery;
import cn.jualn.miniapp.module.activity.model.management.ActivityDraftCommand;
import cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy;
import cn.jualn.miniapp.module.activity.web.query.ActivityDetailResponse;
import cn.jualn.miniapp.module.activity.web.query.ActivitySummaryVO;
import cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction;
import cn.jualn.miniapp.module.eventcontent.model.EventContact;
import cn.jualn.miniapp.module.eventcontent.model.EventContentSection;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentLink;
import cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft;
import cn.jualn.miniapp.module.timeline.model.TimelineSemantic;
import cn.jualn.miniapp.module.timeline.api.schedule.TimelineScheduleConverter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.stereotype.Component;

/**
 * Maps the canonical admin protocol; persistence and lifecycle rules stay in services.
 */
@Component
public class AdminActivityConverter {
    private static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule()).setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);

    public AdminActivityQuery toQuery(AdminActivityPageQuery query) {
        return AdminActivityQuery.builder().deleted(query.isDeleted()).keyword(trim(query.getQ()))
                .ownerOrganizationId(query.getOwnerOrganizationId()).participationCategory(query.getParticipationCategory())
                .publishStatus(publication(query.getPublishStatus()))
                .lifecycleStatus(lifecycle(query.getLifecycleStatus())).sort(query.getSort())
                .page(query.getPage()).pageSize(query.getPageSize()).build();
    }

    public ActivityDraftCommand toDraftCommand(AdminActivitySaveRequest request, Long id, Long operatorId) {
        validateDraft(request);
        return ActivityDraftCommand.builder().canonicalFullReplacement(true).management(request.getManagement()).participationPlan(request.getParticipationPlan()).id(id).operatorId(operatorId)
                .allowRegistrationAfterStart(Boolean.TRUE.equals(request.getAllowRegistrationAfterStart()))
                .title(request.getTitle().trim()).summary(trim(request.getSummary()))
                .category(category(request.getCategory())).organizer(trim(request.getOrganizer()))
                .audienceDepartmentIds(departmentJson(request.getAudienceScope()))
                .audienceSummary(trim(request.getAudienceSummary())).location(trim(request.getPrimaryLocation()))
                .registrationMode(registrationMode(request.getRegistrationMode()))
                .participantMode(participantMode(request.getParticipantMode()))
                .capacity(request.getCapacity()).capacityUnit(capacityUnit(request.getCapacityUnit()))
                .coverAttachmentId(id(request.getCoverAttachmentId(), "coverAttachmentId"))
                .formSchema(request.getRegistrationForm() == null ? null : JSON.valueToTree(request.getRegistrationForm()))
                .timelineItems(request.getTimeline().stream().map(this::timeline).toList())
                .sections(request.getSections().stream().map(this::section).toList())
                .actions(request.getActions().stream().map(this::action).toList())
                .contactsJson(JSON.valueToTree(request.getContacts()).toString())
                .attachmentLinks(request.getAttachments().stream()
                        .map(value -> new AttachmentLink(id(value.getAttachmentId(), "attachmentId"), value.getDisplayOrder()))
                        .toList()).build();
    }

    public AdminActivityPageVO toPageVO(AdminActivityPage page) {
        return AdminActivityPageVO.builder().items(page.getItems().stream().map(this::summary).toList())
                .page(page.getPage()).pageSize(page.getPageSize()).totalItems(page.getTotalItems()).build();
    }

    public AdminActivityDetailResourceVO toDetailVO(AdminActivityDetail value) {
        var draft = new AdminActivityDraftResponse();
        draft.setManagement(value.getManagement());
        draft.setParticipationPlan(value.getParticipationPlan());
        draft.setAllowRegistrationAfterStart(Boolean.TRUE.equals(value.getAllowRegistrationAfterStart()));
        draft.setTitle(value.getTitle());
        draft.setSummary(value.getSummary());
        draft.setCoverAttachmentId(string(value.getCoverAttachmentId()));
        draft.setCategory(category(value.getCategory()));
        draft.setOrganizer(value.getOrganizer());
        draft.setAudienceScope(audience(value.getAudienceDepartmentIds()));
        draft.setAudienceSummary(value.getAudienceSummary());
        draft.setPrimaryLocation(value.getLocation());
        draft.setRegistrationMode(registrationMode(value.getRegistrationMode()));
        draft.setParticipantMode(participantMode(value.getParticipantMode()));
        draft.setCapacity(value.getOfficialCapacity());
        draft.setCapacityUnit(capacityUnit(value.getCapacityUnit()));
        draft.setRegistrationForm(form(value.getFormSchema()));
        draft.setTimeline(safe(value.getTimeline()).stream().sorted(java.util.Comparator
                .comparingInt(cn.jualn.miniapp.module.timeline.model.TimelineFact::getSortOrder)
                .thenComparing(cn.jualn.miniapp.module.timeline.model.TimelineFact::getNodeKey)).map(item -> new ActivityDetailResponse.TimelineNode(
                item.getNodeKey(), timelineType(item.getNodeType()), item.getLabel(), item.getDescription(),
                TimelineScheduleConverter.view(item), item.getLocation(), item.getSortOrder())).toList());
        draft.setSections(safe(value.getSections()).stream().sorted(java.util.Comparator
                .comparingInt(EventContentSection::getSortOrder).thenComparing(EventContentSection::getSectionKey)).map(item -> new ActivityDetailResponse.Section(
                item.getSectionKey(), item.getTitle(), item.getContent(),
                Integer.valueOf(1).equals(item.getContentFormat()) ? "MARKDOWN" : "PLAIN_TEXT", item.getSortOrder())).toList());
        draft.setActions(safe(value.getActions()).stream().sorted(java.util.Comparator
                .comparingInt(EventParticipationAction::getSortOrder).thenComparing(EventParticipationAction::getActionKey)).map(item -> new ActivityDetailResponse.Action(
                item.getActionKey(), actionType(item.getActionType()), item.getLabel(), item.getDescription(),
                item.getTargetValue(), string(item.getAttachmentId()), item.getSortOrder())).toList());
        draft.setContacts(contacts(value.getContactsJson(), null, null).stream().map(item -> new ActivityDetailResponse.Contact(
                item.contactKey(), item.name(), item.contact(), item.remark())).toList());
        draft.setAttachments(safe(value.getAttachments()).stream().map(item ->
                new AdminActivityDraftResponse.AttachmentLink(item.getId().toString(), displayOrder(item.getSortOrder()))).toList());
        return new AdminActivityDetailResourceVO(value.getId().toString(), draft,
                publication(value.getPublishStatus()), lifecycle(value.getLifecycleStatus()),
                time(value.getCreatedAt()), time(value.getUpdatedAt()), time(value.getPublishedAt()), value.getFormVersion()).withParticipation(value.getServiceItemId(), value.getSessionBindings(), value.getAttendancePeople()).withDeletion(time(value.getDeletedAt()), string(value.getDeletedBy()));
    }

    private AdminActivityListVO summary(AdminActivityListItem value) {
        return AdminActivityListVO.builder().volunteerSummary(value.getVolunteerSummary()).owner(value.getOwner()).deletedAt(time(value.getDeletedAt()))
                .stage(new ActivitySummaryVO.Availability(value.getStageState(), time(value.getEvaluatedAt())))
                .mainSchedule(value.getMainScheduleNode() == null ? null : TimelineScheduleConverter.view(value.getMainScheduleNode()))
                .activityId(value.getId().toString()).title(value.getTitle())
                .publishStatus(publication(value.getPublishStatus())).lifecycleStatus(lifecycle(value.getLifecycleStatus()))
                .updatedAt(time(value.getUpdatedAt())).build();
    }

    private TimelineNodeDraft timeline(AdminActivitySaveRequest.TimelineNode value) {
        var builder = TimelineNodeDraft.builder().nodeKey(value.getNodeKey()).nodeType(value.getType())
                .label(value.getTitle().trim()).description(trim(value.getDescription()))
                .location(trim(value.getLocation())).sortOrder(value.getDisplayOrder());
        try {
            TimelineScheduleConverter.apply(value.getSchedule(), builder);
        } catch (IllegalArgumentException exception) {
            throw contractInvalid("/timeline", "INVALID_TIME_RANGE".equals(exception.getMessage())
                    ? "INVALID_TIME_RANGE" : "INVALID_SCHEDULE", exception.getMessage());
        }
        return builder.build();
    }

    private EventContentSection section(AdminActivitySaveRequest.Section value) {
        return EventContentSection.builder().sectionKey(value.getSectionKey()).title(value.getTitle().trim())
                .content(value.getContent()).contentFormat("MARKDOWN".equals(value.getFormat()) ? 1 : 0)
                .sortOrder(value.getDisplayOrder()).build();
    }

    private EventParticipationAction action(AdminActivitySaveRequest.Action value) {
        return EventParticipationAction.builder().actionKey(value.getActionKey()).actionType(actionType(value.getType()))
                .label(value.getTitle().trim()).description(trim(value.getDescription())).targetValue(trim(value.getUrl()))
                .attachmentId(id(value.getAttachmentId(), "attachmentId")).sortOrder(value.getDisplayOrder()).build();
    }

    private void validateDraft(AdminActivitySaveRequest value) {
        unique(value.getTimeline().stream().map(AdminActivitySaveRequest.TimelineNode::getNodeKey).toList(), "nodeKey");
        unique(value.getSections().stream().map(AdminActivitySaveRequest.Section::getSectionKey).toList(), "sectionKey");
        unique(value.getActions().stream().map(AdminActivitySaveRequest.Action::getActionKey).toList(), "actionKey");
        unique(value.getContacts().stream().map(AdminActivitySaveRequest.Contact::getContactKey).toList(), "contactKey");
        unique(value.getAttachments().stream().map(AdminActivitySaveRequest.AttachmentLink::getAttachmentId).toList(), "attachmentId");
        if ((value.getCapacity() == null) != (value.getCapacityUnit() == null))
            throw invalid("capacity与capacityUnit必须同时提供");
        if (value.getAudienceScope() != null) {
            boolean departments = "DEPARTMENTS".equals(value.getAudienceScope().getType());
            if (departments != (value.getAudienceScope().getDepartmentIds() != null
                    && !value.getAudienceScope().getDepartmentIds().isEmpty()))
                throw invalid("audienceScope结构不合法");
            if (departments) unique(value.getAudienceScope().getDepartmentIds(), "departmentId");
        }
        String mode = value.getRegistrationMode();
        if ("NONE".equals(mode) && value.getRegistrationForm() != null) throw invalid("NONE报名方式不能配置平台表单");
        if ("EXTERNAL".equals(mode) && value.getRegistrationForm() != null)
            throw invalid("EXTERNAL报名方式不能配置平台表单");
        if (("MINI_PROGRAM".equals(mode) || "MINI_PROGRAM_AND_EXTERNAL".equals(mode))
                && "TEAM".equals(value.getParticipantMode())) throw invalid("本期平台报名只支持个人");
        if ("TEAM".equals(value.getParticipantMode()) && value.getCapacityUnit() != null
                && !"TEAM".equals(value.getCapacityUnit())) throw invalid("团队参与的容量单位必须为TEAM");
        if ("INDIVIDUAL".equals(value.getParticipantMode()) && value.getCapacityUnit() != null
                && !"PERSON".equals(value.getCapacityUnit())) throw invalid("个人参与的容量单位必须为PERSON");
        Set<String> attachments = new HashSet<>(value.getAttachments().stream()
                .map(AdminActivitySaveRequest.AttachmentLink::getAttachmentId).toList());
        if (value.getCoverAttachmentId() != null && !attachments.contains(value.getCoverAttachmentId()))
            throw invalid("封面必须引用attachments");
        for (var action : value.getActions()) {
            if (action.getDescription() == null && action.getUrl() == null && action.getAttachmentId() == null)
                throw invalid("Action至少需要一种目标信息");
            if (action.getAttachmentId() != null && !attachments.contains(action.getAttachmentId()))
                throw invalid("Action附件必须引用attachments");
            if (Set.of("OFFICIAL_SITE", "EXTERNAL_REGISTRATION", "OFFICIAL_NOTICE").contains(action.getType())
                    && (action.getUrl() == null || !action.getUrl().matches("^https?://.+")))
                throw invalid("该Action需要HTTP(S)地址");
            if ("EMAIL_SUBMISSION".equals(action.getType()) && (action.getUrl() == null || !action.getUrl().startsWith("mailto:")))
                throw invalid("邮件提交需要mailto地址");
        }
        if (value.getRegistrationForm() != null)
            ActivityFormPolicy.schema(JSON.valueToTree(value.getRegistrationForm()));
    }

    private ActivityDetailResponse.RegistrationForm form(JsonNode schema) {
        if (schema == null) return null;
        List<ActivityDetailResponse.FormField> fields = new ArrayList<>();
        List<JsonNode> ordered = new ArrayList<>();
        schema.path("fields").forEach(ordered::add);
        ordered.sort(java.util.Comparator.comparingInt((JsonNode field) -> field.path("displayOrder").asInt())
                .thenComparing(ActivityFormPolicy::fieldKey));
        for (JsonNode field : ordered) {
            String type = field.path("type").asText();
            List<ActivityDetailResponse.FormOption> options = null;
            if (!"TEXT".equals(type)) {
                options = new ArrayList<>();
                for (JsonNode option : field.path("options"))
                    options.add(new ActivityDetailResponse.FormOption(
                            option.path("optionKey").asText(), option.path("label").asText()));
            }
            fields.add(new ActivityDetailResponse.FormField(field.path("fieldKey").asText(), field.path("label").asText(),
                    field.path("purpose").asText(), type, field.path("required").asBoolean(),
                    field.path("displayOrder").asInt(), field.hasNonNull("helpText") ? field.get("helpText").asText() : null,
                    field.hasNonNull("maxLength") ? field.get("maxLength").asInt() : null, options));
        }
        return new ActivityDetailResponse.RegistrationForm(fields, schema.path("allowModification").asBoolean());
    }

    private List<EventContact> contacts(String value, String legacyName, String legacyContact) {
        if (value == null || value.isBlank()) return legacyContact == null ? List.of()
                : List.of(new EventContact("primary", legacyName == null ? "联系人" : legacyName, legacyContact, null));
        try {
            List<EventContact> result = new ArrayList<>();
            for (JsonNode item : JSON.readTree(value))
                result.add(new EventContact(item.path("contactKey").asText(),
                        item.path("name").asText(), item.path("contact").asText(),
                        item.hasNonNull("remark") ? item.get("remark").asText() : null));
            return result;
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Invalid stored contacts", exception);
        }
    }

    private ActivitySummaryVO.AudienceScope audience(String json) {
        if (json != null && !json.isBlank()) {
            try {
                List<String> ids = new ArrayList<>();
                for (JsonNode item : JSON.readTree(json)) ids.add(item.asText());
                if (!ids.isEmpty()) return new ActivitySummaryVO.AudienceScope("DEPARTMENTS", ids);
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Invalid stored audience", exception);
            }
        }
        return json == null ? null : new ActivitySummaryVO.AudienceScope("CAMPUS", null);
    }

    private String departmentJson(AdminActivitySaveRequest.AudienceScope value) {
        return value == null ? null : "CAMPUS".equals(value.getType()) ? "[]" : JSON.valueToTree(value.getDepartmentIds()).toString();
    }

    private ActivityCategory category(String value) {
        return value == null ? null : switch (value) {
            case "LECTURE" -> ActivityCategory.ACADEMIC_SEMINAR;
            case "COMPETITION" -> ActivityCategory.TALENT_SHOW;
            case "SPORTS" -> ActivityCategory.SPORTS_EVENT;
            case "VOLUNTEERING" -> ActivityCategory.VOLUNTEER_SERVICE;
            case "THEMED" -> ActivityCategory.POLITICAL_THEME;
            case "OTHER" -> ActivityCategory.OTHER;
            default -> throw invalid("category不合法");
        };
    }

    private String category(ActivityCategory value) {
        return value == null ? null : switch (value) {
            case ACADEMIC_SEMINAR -> "LECTURE";
            case TALENT_SHOW -> "COMPETITION";
            case SPORTS_EVENT -> "SPORTS";
            case VOLUNTEER_SERVICE -> "VOLUNTEERING";
            case POLITICAL_THEME -> "THEMED";
            case OTHER -> "OTHER";
        };
    }

    private Integer publication(String value) {
        return value == null ? null : switch (value) {
            case "DRAFT" -> 0;
            case "PUBLISHED" -> 1;
            case "UNPUBLISHED" -> 2;
            default -> throw invalid("publishStatus不合法");
        };
    }

    public static String publication(Integer value) {
        return Integer.valueOf(1).equals(value) ? "PUBLISHED" : Integer.valueOf(2).equals(value) ? "UNPUBLISHED" : "DRAFT";
    }

    private Integer lifecycle(String value) {
        return value == null ? null : switch (value) {
            case "ACTIVE" -> 0;
            case "ENDED" -> 1;
            case "CANCELLED" -> 2;
            default -> throw invalid("lifecycleStatus不合法");
        };
    }

    public static String lifecycle(Integer value) {
        return Integer.valueOf(1).equals(value) ? "ENDED" : Integer.valueOf(2).equals(value) ? "CANCELLED" : "ACTIVE";
    }

    private Integer registrationMode(String value) {
        return value == null ? null : switch (value) {
            case "NONE" -> 1;
            case "MINI_PROGRAM" -> 2;
            case "EXTERNAL" -> 3;
            case "MINI_PROGRAM_AND_EXTERNAL" -> 4;
            default -> throw invalid("registrationMode不合法");
        };
    }

    private String registrationMode(Integer value) {
        return value == null ? null : switch (value) {
            case 2 -> "MINI_PROGRAM";
            case 3 -> "EXTERNAL";
            case 4 -> "MINI_PROGRAM_AND_EXTERNAL";
            default -> "NONE";
        };
    }

    private Integer participantMode(String value) {
        if (value == null) return null;
        return switch (value) {
            case "INDIVIDUAL" -> 1;
            case "TEAM" -> 2;
            default -> throw invalid("participantMode不合法");
        };
    }

    private String participantMode(Integer value) {
        // V5/V10 explicitly retained unknown draft values as 0. Never infer INDIVIDUAL.
        if (value == null || value == 0) return null;
        return switch (value) {
            case 1 -> "INDIVIDUAL";
            case 2 -> "TEAM";
            default -> throw new IllegalStateException("Unsupported activity participant mode " + value);
        };
    }

    private Integer capacityUnit(String value) {
        return value == null ? null : "TEAM".equals(value) ? 2 : 1;
    }

    private String capacityUnit(Integer value) {
        return Integer.valueOf(2).equals(value) ? "TEAM" : value == null ? null : "PERSON";
    }

    private String timelineType(String value) {
        return TimelineSemantic.normalizeForRead(value);
    }

    private int actionType(String value) {
        return switch (value) {
            case "OFFICIAL_SITE" -> 1;
            case "JOIN_GROUP" -> 2;
            case "EMAIL_SUBMISSION" -> 3;
            case "OFFICIAL_NOTICE" -> 4;
            case "VIEW_ATTACHMENT" -> 5;
            case "DOWNLOAD" -> 6;
            case "EXTERNAL_REGISTRATION" -> 7;
            default -> 8;
        };
    }

    private String actionType(Integer value) {
        return switch (value == null ? 8 : value) {
            case 1 -> "OFFICIAL_SITE";
            case 2 -> "JOIN_GROUP";
            case 3 -> "EMAIL_SUBMISSION";
            case 4 -> "OFFICIAL_NOTICE";
            case 5 -> "VIEW_ATTACHMENT";
            case 6 -> "DOWNLOAD";
            case 7 -> "EXTERNAL_REGISTRATION";
            default -> "OTHER";
        };
    }

    private LocalDateTime local(OffsetDateTime value) {
        return value == null ? null : value.atZoneSameInstant(TimeConfig.BUSINESS_ZONE).toLocalDateTime();
    }

    private OffsetDateTime time(LocalDateTime value) {
        return value == null ? null : value.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime();
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private String string(Long value) {
        return value == null ? null : value.toString();
    }

    private int displayOrder(Integer value) {
        return value == null ? 0 : value;
    }

    private Long id(String value, String field) {
        if (value == null) return null;
        try {
            long id = Long.parseLong(value);
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException e) {
            throw invalid(field + "不是有效标识");
        }
    }

    private void unique(List<String> values, String field) {
        if (new HashSet<>(values).size() != values.size()) throw invalid(field + "必须唯一");
    }

    private <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }

    private ContractProblemException invalid(String message) {
        return ContractProblemException.badRequest(message);
    }

    private ContractProblemException contractInvalid(
            String pointer, String code, String message) {
        return ContractProblemException.validation(
                new ContractProblemException.Violation(
                        "body", pointer, code, message));
    }
}
