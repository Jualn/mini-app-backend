package cn.jualn.miniapp.module.activity.web.registration;

import cn.jualn.miniapp.module.activity.web.management.AdminActivityConverter;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationBO;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationContractPageBO;
import cn.jualn.miniapp.module.activity.web.registration.AdminActivityRegistrationQuery;
import cn.jualn.miniapp.module.activity.web.registration.AdminActivityRegistrationPageResourceVO;
import cn.jualn.miniapp.module.activity.web.registration.AdminActivityRegistrationResourceVO;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

@Component
public class AdminActivityRegistrationResourceConverter {

    public record CandidatePage(List<Candidate> items, int page, int pageSize, long totalItems) { }
    public record Candidate(String activityId, String title, String publishStatus, String lifecycleStatus) { }

    public CandidatePage candidates(cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationCandidatePageBO page) {
        var items = page.items().stream().map(item -> new Candidate(Long.toString(item.activityId()), item.title(),
                AdminActivityConverter.publication(item.publishStatus()),
                AdminActivityConverter.lifecycle(item.lifecycleStatus()))).toList();
        return new CandidatePage(items, page.page(), page.pageSize(), page.totalItems());
    }

    public Integer status(AdminActivityRegistrationQuery query) {
        return status(query.getStatus());
    }

    public Integer status(String value) {
        if (value == null) return null;
        return switch (value) {
            case "SUBMITTED" -> 1;
            case "CANCELLED" -> 2;
            default -> throw ContractProblemException.badRequest("invalid registration status");
        };
    }

    public AdminActivityRegistrationPageResourceVO page(ActivityRegistrationContractPageBO value) {
        return new AdminActivityRegistrationPageResourceVO(value.items().stream().map(this::registration).toList(),
                value.page(), value.pageSize(), value.totalItems());
    }

    public AdminActivityRegistrationResourceVO registration(ActivityRegistrationBO value) {
        var data = Objects.requireNonNull(value.getFormData(), "registration answers");
        if (!data.isObject()) throw new IllegalStateException("Stored registration answers must be an object");
        List<AdminActivityRegistrationResourceVO.Answer> answers = new ArrayList<>();
        data.fields().forEachRemaining(entry -> answers.add(
                new AdminActivityRegistrationResourceVO.Answer(entry.getKey(), entry.getValue())));
        return new AdminActivityRegistrationResourceVO(value.getId().toString(), value.getActivityId().toString(),
                value.getUserId().toString(), Integer.valueOf(2).equals(value.getStatus()) ? "CANCELLED" : "SUBMITTED",
                Objects.requireNonNull(value.getFormVersion(), "registration form version"), answers,
                time(Objects.requireNonNull(value.getSubmittedAt(), "submitted time")),
                time(Objects.requireNonNull(value.getUpdatedAt(), "updated time")), time(value.getCancelledAt()), etag(value),
                value.getInvalidatedAt() != null && value.getInvalidatedBy() != null && value.getInvalidReason() != null
                    ? new AdminActivityRegistrationResourceVO.Invalidation(value.getInvalidatedBy().toString(), time(value.getInvalidatedAt()), value.getInvalidReason()) : null);
    }

    public static String etag(ActivityRegistrationBO value) {
        return "\"activity-registration-" + value.getId() + "-v" + Objects.requireNonNull(value.getContractVersion()) + "\"";
    }

    private OffsetDateTime time(LocalDateTime value) {
        return value == null ? null : value.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime();
    }
}
