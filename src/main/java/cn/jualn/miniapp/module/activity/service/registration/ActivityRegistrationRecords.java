package cn.jualn.miniapp.module.activity.service.registration;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.entity.ActivityRegistration;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityRegistrationMapper;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.activity.model.registration.MyActivityRegistrationPage;
import cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicHistory;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.display;
import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.parse;
import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.require;

/** Personal history and shared registration results. Reading a receipt does not grant access to its activity. */
@Service
@RequiredArgsConstructor
public class ActivityRegistrationRecords {
    private final ActivityMapper activityMapper;
    private final ActivityRegistrationMapper registrationMapper;
    private final ActivityRegistrationForms forms;
    private final ActivityParticipationManagement participation;
    private final ActivityPublicHistory publicHistory;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MyActivityRegistrationPage pageMine(String cursor, Integer status, int pageSize) {
        long userId = UserContext.requireUserId();
        validateStatus(status);
        require(pageSize >= 1 && pageSize <= 100, "分页大小须为1至100");
        var seek = ActivityRegistrationCursor.decode(cursor, userId, status);
        var rows = registrationMapper.pageMine(userId, status, seek == null ? null : seek.submittedAt(),
                seek == null ? null : seek.id(), pageSize + 1);
        boolean more = rows.size() > pageSize;
        if (more) rows = rows.subList(0, pageSize);
        if (rows.isEmpty()) return new MyActivityRegistrationPage(List.of(), null);
        var ids = rows.stream().map(ActivityRegistration::getActivityId).distinct().toList();
        var activities = activityMapper.selectRegistrationActivities(ids).stream()
                .collect(Collectors.toMap(Activity::getId, Function.identity()));
        var timelines = forms.timelines(ids);
        var sessions = sessions(rows);
        LocalDateTime now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        var assigned = participation.placements(rows.stream().filter(row->row.getAvailableSessions()!=null)
                .map(ActivityRegistration::getId).toList());
        var items = rows.stream().map(row -> {
            Activity activity = activities.get(row.getActivityId());
            if (activity == null) throw new IllegalStateException("Historical registration has no activity");
            var nodes = timelines.getOrDefault(activity.getId(), List.of());
            return new MyActivityRegistrationPage.Item(publicHistory.read(activity, now, nodes),
                    withOffers(row,detail(row, parse(activity.getFormSchema()), activity, sessions.get(row.getId()), now, nodes),assigned));
        }).toList();
        String next = more ? ActivityRegistrationCursor.encode(userId, status, rows.get(rows.size() - 1)) : null;
        return new MyActivityRegistrationPage(items, next);
    }

    public ActivityRegistrationDetails getMine(Long activityId) {
        ActivityRegistration row = mine(activityId, UserContext.requireUserId());
        if (row == null) return null;
        // Historical answers remain readable after cancellation, take-down and soft deletion.
        Activity a = activityMapper.selectRegistrationActivity(activityId);
        require(a != null, "活动不存在");
        return detail(row, parse(a.getFormSchema()), a);
    }

    ActivityRegistration mine(Long id, Long userId) {
        return registrationMapper.selectOne(Wrappers.<ActivityRegistration>lambdaQuery()
                .eq(ActivityRegistration::getActivityId, id).eq(ActivityRegistration::getUserId, userId));
    }

    ActivityRegistrationDetails detail(ActivityRegistration r, JsonNode schema) {
        return detail(r, schema, null);
    }

    ActivityRegistrationDetails detail(ActivityRegistration r, JsonNode schema, Activity activity) {
        boolean active = Integer.valueOf(1).equals(r.getStatus());
        var nodes = active && activity != null ? forms.timeline(activity.getId()) : List.<TimelineFact>of();
        var result=detail(r, schema, activity, active && r.getAvailableSessions()==null ? participation.assigned(r.getId()) : null,
                LocalDateTime.now(TimeConfig.BUSINESS_ZONE), nodes);
        return r.getAvailableSessions()==null ? result : withOffers(r,result,participation.placements(List.of(r.getId())));
    }

    private ActivityRegistrationDetails withOffers(ActivityRegistration record,ActivityRegistrationDetails detail,
                                                    Map<Long,List<String>> assignments) {
        if(record.getAvailableSessions()!=null){
            var values=new ArrayList<String>();
            parse(record.getAvailableSessions()).forEach(node->values.add(node.asText()));
            detail.setAvailableSessionIds(values);
            detail.setMaxSessions(record.getMaxSessions());
            detail.setAssignedSessionIds(assignments.getOrDefault(record.getId(),List.of()));
            detail.setSessionId(null);
        }
        return detail;
    }

    private Map<Long, String> sessions(List<ActivityRegistration> rows) {
        var active = rows.stream().filter(r -> Integer.valueOf(1).equals(r.getStatus()) && r.getAvailableSessions()==null)
                .map(ActivityRegistration::getId).distinct().toList();
        return active.isEmpty() ? Map.of() : participation.assignedSessions(active);
    }

    List<ActivityRegistrationDetails> adminDetails(List<ActivityRegistration> rows, JsonNode schema) {
        var sessions = sessions(rows);
        return rows.stream().map(row -> detail(row, schema, null, sessions.get(row.getId()), null, List.of())).toList();
    }

    private ActivityRegistrationDetails detail(ActivityRegistration r, JsonNode schema, Activity activity,
                                               String session, LocalDateTime now, List<TimelineFact> nodes) {
        if (schema == null) schema = com.fasterxml.jackson.databind.node.MissingNode.getInstance();
        ActivityRegistrationDetails b = new ActivityRegistrationDetails();
        b.setId(r.getId());
        b.setSessionId(session);
        b.setActivityId(r.getActivityId());
        b.setUserId(r.getUserId());
        b.setStatus(r.getStatus() == 3 ? 2 : r.getStatus());
        b.setContractVersion(r.getContractVersion());
        b.setFormVersion(r.getFormVersion());
        b.setUpdatedAt(r.getUpdatedAt());
        b.setSubmittedAt(r.getSubmittedAt());
        b.setCancelledAt(r.getStatus() == 1 ? null : (r.getCancelledAt() != null ? r.getCancelledAt() : r.getInvalidatedAt()));
        if (b.getStatus() == 2 && b.getCancelledAt() == null)
            throw new IllegalStateException("Historical cancelled registration has no trustworthy cancellation time: " + r.getId());
        b.setInvalidatedAt(r.getInvalidatedAt());
        b.setInvalidatedBy(r.getInvalidatedBy());
        b.setInvalidReason(r.getInvalidReason());
        b.setFormData(parse(r.getFormData()));
        List<ActivityRegistrationDetails.Answer> answers = new ArrayList<>();
        for (JsonNode f : schema.path("fields")) {
            String key = ActivityFormPolicy.fieldKey(f);
            answers.add(new ActivityRegistrationDetails.Answer(key, f.get("label").asText(),
                    ActivityFormPolicy.fieldType(f), display(f, b.getFormData().get(key))));
        }
        b.setCanCancel(Integer.valueOf(1).equals(r.getStatus()) && activity != null && forms.canCancel(activity, now, nodes));
        b.setCanModify(Integer.valueOf(1).equals(r.getStatus()) && schema.path("allowModification").asBoolean(true)
                && activity != null && "OPEN".equals(forms.state(activity, now, nodes)));
        b.setAnswers(answers);
        return b;
    }

    static void validateStatus(Integer status) {
        require(status == null || Set.of(1, 2).contains(status), "报名状态不合法");
    }
}
