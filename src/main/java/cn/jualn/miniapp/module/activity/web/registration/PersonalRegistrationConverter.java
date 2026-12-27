package cn.jualn.miniapp.module.activity.web.registration;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.activity.model.registration.RegistrationVersionCondition;
import cn.jualn.miniapp.common.exception.ContractProblemException;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

@Component
public class PersonalRegistrationConverter {
    private static final Pattern ETAG = Pattern.compile(
            "\"activity-registration-([1-9][0-9]*)-v([1-9][0-9]*)\"");

    public RegistrationVersionCondition versionCondition(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            return null;
        }
        var match = ETAG.matcher(ifMatch.trim());
        if (!match.matches()) {
            throw ContractProblemException.preconditionFailed();
        }
        try {
            return new RegistrationVersionCondition(Long.parseLong(match.group(1)), Long.parseLong(match.group(2)));
        } catch (NumberFormatException exception) {
            throw ContractProblemException.preconditionFailed();
        }
    }

    public PersonalRegistrationVO toVO(ActivityRegistrationDetails value) {
        String status = switch (Objects.requireNonNull(value.getStatus(), "registration status")) {
            case 1 -> "SUBMITTED";
            case 2 -> "CANCELLED";
            default -> throw new IllegalStateException("Unsupported personal registration status");
        };
        var data = Objects.requireNonNull(value.getFormData(), "registration answers");
        if (!data.isObject()) {
            throw new IllegalStateException("Stored registration answers must be an object");
        }
        var answers = data.properties().stream()
                .map(entry -> new PersonalRegistrationVO.Answer(
                        entry.getKey(), entry.getValue()))
                .toList();
        return new PersonalRegistrationVO(value.getId().toString(), value.getActivityId().toString(),
                status, Objects.requireNonNull(value.getFormVersion(), "registration form version"),
                answers, time(Objects.requireNonNull(value.getSubmittedAt(), "submitted time")),
                time(Objects.requireNonNull(value.getUpdatedAt(), "updated time")), time(value.getCancelledAt()),
                Objects.requireNonNull(value.getCanModify(), "modification capability"),
                Objects.requireNonNull(value.getCanCancel(), "cancellation capability"),
                value.getStatus() == 2 ? value.getInvalidatedAt() != null ? value.getInvalidatedBy() != null && value.getInvalidReason() != null ? "ADMIN" : "UNKNOWN" : "SELF" : null,
                value.getStatus() == 2 ? value.getInvalidReason() : null, value.getSessionId(),value.getAvailableSessionIds(),value.getMaxSessions(),value.getAssignedSessionIds());
    }

    private OffsetDateTime time(LocalDateTime value) {
        return value == null ? null : value.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime();
    }
}
