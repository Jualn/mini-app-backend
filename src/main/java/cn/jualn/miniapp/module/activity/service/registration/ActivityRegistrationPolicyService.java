package cn.jualn.miniapp.module.activity.service.registration;

import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement;
import cn.jualn.miniapp.module.activity.service.query.PublishedActivity;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ActivityRegistrationPolicyService {
    private final ActivityVisibility visibility;
    private final ActivityParticipationManagement participation;
    private final ActivityMapper activities;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    private static final String RESOURCE = "activity-registration-policy";
    private static final Set<String> AUDIENCE_FIELDS = Set.of("organizationIds", "developmentStageIds", "personIds",
            "cohortIds", "admissionYears", "excludedAdmissionYears");


    @Transactional(readOnly = true)
    public PolicyResource get(long operator, long activityId) {
        participation.require(operator, activityId, "activity:edit");
        return resource(requireActivity(activities.selectByIdNotDeleted(activityId)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PolicyResource replace(long operator, long activityId, String ifMatch, JsonNode request) {
        participation.require(operator, activityId, "activity:edit");
        Activity activity = requireActivity(activities.selectForUpdate(activityId));
        long version = activity.getRegistrationPolicyVersion();
        StrongEtag.require(ifMatch, RESOURCE, activityId, version);
        if (activity.getPublishedAt() != null || !Integer.valueOf(0).equals(activity.getPublishStatus())) {
            throw ContractProblemException.conflict("service-state-conflict", "首次发布后不可设置报名资格");
        }
        JsonNode audience = requestAudience(request);
        participation.validateAudience(activityId, audience);
        if (audience != null && !Integer.valueOf(2).equals(activity.getRegistrationMode())) {
            throw ContractProblemException.conflict("service-state-conflict", "受限报名资格仅适用于纯平台报名");
        }
        if (activities.replaceRegistrationAudience(activityId, audience == null ? null : audience.toString(), version) != 1) {
            throw ContractProblemException.preconditionFailed();
        }
        return new PolicyResource(policy(audience), StrongEtag.of(RESOURCE, activityId, version + 1));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Eligibility eligibility(long user, long activityId) {
        Activity activity = activities.selectByIdNotDeleted(activityId);
        PublishedActivity.require(activity);
        visibility.requireVisible(activityId, user);
        if (!Integer.valueOf(2).equals(activity.getRegistrationMode())
                && !Integer.valueOf(4).equals(activity.getRegistrationMode())) {
            throw ContractProblemException.notFound("活动不存在");
        }
        return evaluate(user, activity);
    }

    public void requireEligible(long user, Activity activity) {
        if ("DENIED".equals(evaluate(user, activity).status())) {
            throw new ContractProblemException(HttpStatus.FORBIDDEN,
                    "/problems/activity-registration-ineligible", "当前账号不符合活动报名资格");
        }
    }

    private Eligibility evaluate(long user, Activity activity) {
        JsonNode audience = storedAudience(activity);
        if (audience == null) return new Eligibility("ALLOWED", null);
        try {
            return evaluateAudience(user, audience);
        } catch (DataAccessException failure) {
            throw unavailable();
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.SERVICE_UNAVAILABLE) throw unavailable();
            throw failure;
        }
    }

    private Eligibility evaluateAudience(long user, JsonNode audience) {
        people.lock(false);
        String personId = people.trustedBoundPerson(user);
        if (personId == null) return new Eligibility("DENIED", "PERSON_BINDING_REQUIRED");
        var year = people.admissionYear(personId);
        if (audience.has("excludedAdmissionYears") && (year == null || contains(audience.path("excludedAdmissionYears"), year.toString())))
            return new Eligibility("DENIED", "NOT_IN_AUDIENCE");
        if (contains(audience.path("personIds"), personId)) return new Eligibility("ALLOWED", null);

        var organizations = audience.path("organizationIds");
        var stages = audience.path("developmentStageIds");
        if (audience.has("admissionYears") && (year == null || !contains(audience.path("admissionYears"), year.toString())))
            return new Eligibility("DENIED", "NOT_IN_AUDIENCE");
        if (audience.has("cohortIds") && !contains(audience.path("cohortIds"), people.currentCohort(personId)))
            return new Eligibility("DENIED", "NOT_IN_AUDIENCE");
        if (organizations.isMissingNode() && stages.isMissingNode() && !audience.has("admissionYears") && !audience.has("cohortIds"))
            return new Eligibility("DENIED", "NOT_IN_AUDIENCE");
        var now = people.now();
        if (!organizations.isMissingNode() && !matchesOrganizations(personId, organizations, now)) {
            return new Eligibility("DENIED", "NOT_IN_AUDIENCE");
        }
        if (!stages.isMissingNode() && !contains(stages, people.developmentStage(personId, now))) {
            return new Eligibility("DENIED", "NOT_IN_AUDIENCE");
        }
        return new Eligibility("ALLOWED", null);
    }

    private boolean matchesOrganizations(String personId, JsonNode organizations, LocalDateTime now) {
        if (people.positiveOrganizations(personId, now).stream().anyMatch(id -> contains(organizations, id))) {
            return true;
        }
        for (JsonNode value : organizations) {
            String id = value.asText();
            var organization = people.organizationFact(id);
            if (organization == null) throw unavailable();
            if ("ACTIVE".equals(organization.status()) && people.cycle(personId, id, now) != null) return true;
        }
        return false;
    }

    private static boolean contains(JsonNode values, String expected) {
        for (JsonNode value : values) {
            if (value.asText().equals(expected)) return true;
        }
        return false;
    }

    private PolicyResource resource(Activity activity) {
        return new PolicyResource(policy(storedAudience(activity)),
                StrongEtag.of(RESOURCE, activity.getId(), activity.getRegistrationPolicyVersion()));
    }

    private static Policy policy(JsonNode audience) {
        return new Policy(audience == null ? "OPEN" : "RESTRICTED", audience);
    }

    private JsonNode storedAudience(Activity activity) {
        if (activity.getRegistrationAudience() == null) return null;
        try {
            JsonNode audience = json.readTree(activity.getRegistrationAudience());
            if (validAudience(audience)) return audience;
        } catch (com.fasterxml.jackson.core.JsonProcessingException ignored) {
            // Unreadable persisted criteria fail closed.
        }
        throw unavailable();
    }

    private static ContractProblemException unavailable() {
        return ContractProblemException.serviceUnavailable("报名资格数据不可用");
    }

    private static JsonNode requestAudience(JsonNode request) {
        if (request != null && request.isObject()) {
            String mode = request.path("mode").asText();
            if ("OPEN".equals(mode) && request.size() == 1) return null;
            if ("RESTRICTED".equals(mode) && request.size() == 2 && validAudience(request.get("audience"))) {
                return request.get("audience");
            }
        }
        throw ContractProblemException.validation(
                new ContractProblemException.Violation("body", "#", "INVALID_VALUE", "报名资格策略格式不合法"));
    }

    private static boolean validAudience(JsonNode audience) {
        if (audience == null || !audience.isObject() || audience.isEmpty()
                || audience.size() == 1 && audience.has("excludedAdmissionYears")) {
            return false;
        }

        for (var field : audience.properties()) {
            JsonNode values = field.getValue();
            boolean years = field.getKey().endsWith("Years");

            if (!AUDIENCE_FIELDS.contains(field.getKey())
                    || !values.isArray()
                    || values.isEmpty()
                    || !years && values.size() > 100) {
                return false;
            }

            Set<String> seen = new HashSet<>();
            for (var value : values) {
                if (years) {
                    if (!value.isIntegralNumber()
                            || !value.canConvertToInt()
                            || value.intValue() < 1000
                            || value.intValue() > 9999
                            || !seen.add(value.asText())) {
                        return false;
                    }
                    continue;
                }

                if (!value.isTextual()
                        || value.asText().isEmpty()
                        || value.asText().length() > 128
                        || !seen.add(value.asText())) {
                    return false;
                }
            }
        }

        return true;
    }

    private static Activity requireActivity(Activity activity) {
        if (activity == null) throw ContractProblemException.notFound("活动不存在");
        return activity;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Policy(String mode, JsonNode audience) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Eligibility(String status, String reason) {
    }

    public record PolicyResource(Policy policy, String etag) {
    }
}
