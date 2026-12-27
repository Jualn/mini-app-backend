package cn.jualn.miniapp.module.activity.service.registration;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.entity.ActivityRegistration;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityRegistrationMapper;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationWriteResult;
import cn.jualn.miniapp.module.activity.model.registration.RegistrationVersionCondition;
import cn.jualn.miniapp.module.activity.service.notification.ActivityReminderCatchUp;
import cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;

import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.*;

/** Sole writer of registration state, including assignment, release and first administrative disposal. */
@Service
@RequiredArgsConstructor
public class ActivityRegistrationService {
    private final ActivityVisibility visibility;
    private final ActivityParticipationManagement participation;
    private final CurrentAuthorization authorization;
    private final ActivityMapper activityMapper;
    private final ActivityRegistrationMapper registrationMapper;
    private final ActivityRegistrationForms forms;
    private final ActivityRegistrationRecords records;
    private final ActivityReminderCatchUp reminderCatchUp;
    private final ActivityRegistrationPolicyService registrationPolicy;

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ActivityRegistrationWriteResult submitContract(Long activityId, String formVersion, JsonNode answers,
            RegistrationVersionCondition expectedVersion, String sessionId) {
        return submitContract(activityId,formVersion,answers,expectedVersion,sessionId,null,null);
    }

    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ActivityRegistrationWriteResult submitContract(Long activityId,String formVersion,JsonNode answers,RegistrationVersionCondition expectedVersion,
            String sessionId,java.util.List<String> available,Integer maximum) {
        Long userId = UserContext.requireUserId();
        Activity activity = forms.lockVisible(activityId);
        registrationConflict(activity.getFormVersion() != null && activity.getFormVersion().equals(formVersion),
                "registration-form-changed", "表单版本已变化");
        ActivityRegistration existing = records.mine(activityId, userId);
        assertNotInvalidated(existing);
        JsonNode schema = parse(activity.getFormSchema());
        JsonNode normalized = normalizedAnswers(schema, answerObject(answers));
        if (existing != null && existing.getStatus() == 1) {
            throw ContractProblemException.conflict(
                    "registration-already-exists", "An active registration already exists");
        }
        registrationConflict(existing == null || (existing.getStatus() == 2 || existing.getStatus() == 3),
                "registration-state-conflict", "报名状态不允许恢复");
        if (existing != null) requireVersion(expectedVersion, existing);
        registrationPolicy.requireEligible(userId, activity);
        assertSubmissionOpen(activity);
        LocalDateTime now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        boolean created = existing == null;
        if (created) {
            existing = new ActivityRegistration();
            existing.setActivityId(activityId);
            existing.setUserId(userId);
            existing.setFormData(normalized.toString());
            existing.setFormVersion(activity.getFormVersion());
            existing.setStatus(1);
            existing.setSubmittedAt(now);
            existing.setCreatedAt(now);
            existing.setUpdatedAt(now);
            require(registrationMapper.insert(existing) == 1, "报名提交失败");
        } else {
            if (registrationMapper.restoreVersioned(existing.getId(), version(existing), normalized.toString(),
                    activity.getFormVersion(), now) != 1) throw ContractProblemException.preconditionFailed();
        }
        participation.assign(activityId, existing.getId(), userId, sessionId,available,maximum);
        ManagedPersonService.recheckBeforeCommit(() -> {
            visibility.requireVisible(activityId, userId);
            registrationPolicy.requireEligible(userId, activity);
        });
        reminderCatchUp.joined(activity, userId, true);
        return new ActivityRegistrationWriteResult(records.detail(records.mine(activityId, userId), schema, activity), created);
    }

    @Transactional(rollbackFor = Exception.class)
    public ActivityRegistrationDetails replaceMineContract(Long activityId, String formVersion, JsonNode answers,
            RegistrationVersionCondition expectedVersion, String sessionId) {
        return replaceMineContract(activityId,formVersion,answers,expectedVersion,sessionId,null,null);
    }

    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ActivityRegistrationDetails replaceMineContract(Long activityId,String formVersion,JsonNode answers,RegistrationVersionCondition expectedVersion,
            String sessionId,java.util.List<String> available,Integer maximum) {
        Long userId = UserContext.requireUserId();
        Activity activity = forms.lockVisible(activityId);
        registrationConflict(activity.getFormVersion() != null && activity.getFormVersion().equals(formVersion),
                "registration-form-changed", "表单版本已变化");
        ActivityRegistration existing = records.mine(activityId, userId);
        if (existing == null) throw ContractProblemException.notFound("报名记录不存在");
        registrationConflict(existing.getStatus() == 1,
                "registration-state-conflict", "已取消报名不能通过修改接口恢复");
        requireVersion(expectedVersion, existing);
        if (sessionId != null && (existing.getAvailableSessions()!=null || !sessionId.equals(participation.assigned(existing.getId()))))
            throw ContractProblemException.conflict("registration-state-conflict", "修改不能变更场次");
        JsonNode schema = parse(activity.getFormSchema());
        registrationConflict(schema.path("allowModification").asBoolean(true),
                "registration-modification-disabled", "当前表单不允许修改");
        boolean open="OPEN".equals(forms.state(activity, LocalDateTime.now(TimeConfig.BUSINESS_ZONE)));
        registrationConflict(open,
                "registration-not-open", "当前不在可修改报名的时间或状态");
        if (available != null || maximum != null) {
            require(available != null, "修改参与上限时须提交完整的可参与范围");
            updateOffers(activity, existing, available, maximum, open);
        }
        JsonNode normalized = normalizedAnswers(schema, answerObject(answers));
        LocalDateTime now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        if (registrationMapper.replaceVersioned(existing.getId(), version(existing), normalized.toString(), now) != 1)
            throw ContractProblemException.preconditionFailed();
        return records.detail(records.mine(activityId, userId), schema, activity);
    }

    private void updateOffers(Activity activity, ActivityRegistration registration, java.util.List<String> offered,
                              Integer maximum, boolean open) {
        boolean expanding=participation.changeAvailability(registration,offered,maximum,open);
        if (expanding) registrationPolicy.requireEligible(registration.getUserId(),activity);
        ManagedPersonService.recheckBeforeCommit(()->{
            visibility.requireVisible(activity.getId(),registration.getUserId());
            if (expanding) registrationPolicy.requireEligible(registration.getUserId(),activity);
        });
    }

    /** Availability is independent of form changes and does not rewrite its answers or frozen schema. */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ActivityRegistrationDetails replaceAvailability(Long activityId, RegistrationVersionCondition expectedVersion,
                                                            JsonNode body) {
        require(body != null && body.isObject() && body.path("availableSessionIds").isArray()
                && body.size() == (body.has("maxSessions") ? 2 : 1), "请提交完整可参与范围");
        var offered = new java.util.ArrayList<String>();
        for (var id : body.path("availableSessionIds")) {
            require(id.isTextual() && !id.asText().isBlank() && id.asText().length() <= 128
                    && offered.size() < 100 && !offered.contains(id.asText()), "可参与场次不合法");
            offered.add(id.asText());
        }
        Integer maximum = null;
        if (body.has("maxSessions")) {
            var limit = body.path("maxSessions");
            require(limit.isIntegralNumber() && limit.canConvertToInt() && limit.intValue() >= 1 && limit.intValue() <= 100,
                    "最多参加场数应为1至100");
            maximum = limit.intValue();
        }
        long user = UserContext.requireUserId();
        Activity activity = forms.lockVisible(activityId);
        ActivityRegistration existing = records.mine(activityId, user);
        if (existing == null) throw ContractProblemException.notFound("报名记录不存在");
        requireVersion(expectedVersion, existing);
        registrationConflict(existing.getStatus() == 1 && existing.getAvailableSessions() != null,
                "registration-state-conflict", "当前报名不支持调整可参与时段");
        LocalDateTime now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        String state = forms.state(activity, now);
        registrationConflict("OPEN".equals(state) || "CLOSED".equals(state),
                "registration-not-open", "当前不可调整参与时段");
        updateOffers(activity, existing, offered, maximum, "OPEN".equals(state));
        if (registrationMapper.touchAvailability(existing.getId(), version(existing), now) != 1)
            throw ContractProblemException.preconditionFailed();
        return records.detail(records.mine(activityId, user), parse(activity.getFormSchema()), activity);
    }

    @Transactional(rollbackFor = Exception.class)
    public ActivityRegistrationDetails cancelMineContract(Long activityId, RegistrationVersionCondition expectedVersion) {
        Long userId = UserContext.requireUserId();
        Activity activity = forms.lockVisible(activityId);
        ActivityRegistration existing = records.mine(activityId, userId);
        if (existing == null) throw ContractProblemException.notFound("报名记录不存在");
        requireVersion(expectedVersion, existing);
        if (existing.getStatus() == 2 || existing.getStatus() == 3)
            return records.detail(existing, parse(activity.getFormSchema()), activity);
        registrationConflict(existing.getStatus() == 1,
                "registration-state-conflict", "报名状态不可取消");
        registrationConflict(forms.canCancel(activity), "registration-cancellation-closed", "当前活动已关闭取消报名");
        participation.release(activityId, existing.getId());
        if (registrationMapper.cancelVersioned(existing.getId(), version(existing), LocalDateTime.now(TimeConfig.BUSINESS_ZONE)) != 1)
            throw ContractProblemException.preconditionFailed();
        return records.detail(records.mine(activityId, userId), parse(activity.getFormSchema()), activity);
    }

    private void assertSubmissionOpen(Activity activity) {
        registrationConflict("OPEN".equals(forms.state(activity, LocalDateTime.now(TimeConfig.BUSINESS_ZONE))),
                "registration-not-open", "当前不在可提交报名的时间或状态");
        registrationConflict(Integer.valueOf(1).equals(activity.getParticipantMode()),
                "registration-not-open", "平台表单仅支持个人及明确截止时刻");
        long submitted = forms.count(activity.getId());
        registrationConflict(activity.getCapacity() == null || submitted < activity.getCapacity(),
                "activity-full", "平台收表名额已满");
    }

    private JsonNode answerObject(JsonNode answers) {
        require(answers != null && answers.isArray() && answers.size() <= 30, "answers必须为数组");
        var object = JsonNodeFactory.instance.objectNode();
        for (JsonNode answer : answers) {
            require(answer.isObject() && answer.size() == 2 && answer.has("fieldKey") && answer.has("value"), "答案结构不合法");
            String key = answer.path("fieldKey").asText();
            require(!key.isBlank() && !object.has(key) && !answer.get("value").isNull(), "答案字段重复、为空或缺失");
            object.set(key, answer.get("value"));
        }
        return object;
    }

    private long version(ActivityRegistration registration) {
        return Objects.requireNonNull(registration.getContractVersion(), "registration version");
    }

    private void requireVersion(RegistrationVersionCondition expectedVersion, ActivityRegistration registration) {
        if (expectedVersion == null) {
            throw ContractProblemException.preconditionRequired();
        }
        if (expectedVersion.registrationId() != registration.getId()
                || expectedVersion.version() != version(registration)) {
            throw ContractProblemException.preconditionFailed();
        }
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ActivityRegistrationDetails invalidateContract(Long activityId, Long registrationId, String reason,
                                                      RegistrationVersionCondition expected) {
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        authorization.requireWork(actor, "ACTIVITY_REGISTRATION_DISPOSE", "ACTIVITY",
                "activity:registration:read", "activity:registration:dispose");
        if (reason == null || reason.isBlank() || reason.codePointCount(0, reason.length()) > 500)
            throw ContractProblemException.validation(new ContractProblemException.Violation("body", "/reason", "INVALID", "A reason of 1 to 500 characters is required"));
        Activity activity = activityMapper.lockRegistrationActivity(activityId);
        if (activity == null) throw ContractProblemException.notFound("资源不存在");
        ActivityRegistration row = registrationMapper.selectOne(Wrappers.<ActivityRegistration>lambdaQuery()
                .eq(ActivityRegistration::getActivityId, activityId).eq(ActivityRegistration::getId, registrationId));
        if (row == null) throw ContractProblemException.notFound("资源不存在");
        requireVersion(expected, row);
        if (row.getStatus() == 2 || row.getStatus() == 3) return records.detail(row, parse(activity.getFormSchema()));
        registrationConflict(row.getStatus() == 1 && forms.invalidationOpen(activity),
                "registration-cancellation-closed", "The registration can no longer be cancelled");
        participation.release(activityId, row.getId());
        if (registrationMapper.invalidate(row.getId(), actor, reason.trim(),
                LocalDateTime.now(TimeConfig.BUSINESS_ZONE)) != 1) throw ContractProblemException.preconditionFailed();
        return records.detail(record(activityId, registrationId), parse(activity.getFormSchema()));
    }

    private static void assertNotInvalidated(ActivityRegistration row) {
        if (row != null && (Integer.valueOf(3).equals(row.getStatus()) || row.getInvalidatedAt() != null))
            throw ContractProblemException.conflict("registration-invalidated", "An administratively invalidated registration cannot be restored");
    }

    private ActivityRegistration record(Long id, Long registrationId) {
        ActivityRegistration row = registrationMapper.selectOne(Wrappers.<ActivityRegistration>lambdaQuery()
                .eq(ActivityRegistration::getId, registrationId).eq(ActivityRegistration::getActivityId, id));
        require(row != null, "报名记录不存在");
        return row;
    }
}
