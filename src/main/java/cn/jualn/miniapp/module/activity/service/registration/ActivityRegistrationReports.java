package cn.jualn.miniapp.module.activity.service.registration;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationCandidates;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationPage;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.entity.ActivityRegistration;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityRegistrationMapper;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.parse;
import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.require;

/** Authorized admin reads: candidate activities, applicant pages and locked exports. */
@Service
@RequiredArgsConstructor
public class ActivityRegistrationReports {
    private final CurrentAuthorization authorization;
    private final ActivityMapper activityMapper;
    private final ActivityRegistrationMapper registrationMapper;
    private final ActivityRegistrationForms forms;
    private final ActivityRegistrationRecords records;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ActivityRegistrationCandidates pageCandidates(long operator, String q, int page, int pageSize) {
        authorization.requireActivityRegistrationRead(operator);
        String keyword = q == null ? null : q.strip();
        if (q != null && (keyword.isEmpty() || q.codePointCount(0, q.length()) > 200)) {
            throw cn.jualn.miniapp.common.web.AdminQuery.invalid("q");
        }
        if (page < 1) throw cn.jualn.miniapp.common.web.AdminQuery.invalid("page");
        if (pageSize < 1 || pageSize > 100) throw cn.jualn.miniapp.common.web.AdminQuery.invalid("pageSize");
        // The current registration permission covers the explicit Activity platform as a whole.
        long total = activityMapper.countRegistrationCandidates(keyword);
        long offset = ((long) page - 1) * pageSize;
        return new ActivityRegistrationCandidates(offset >= total ? List.of()
                : activityMapper.registrationCandidates(keyword, offset, pageSize), page, pageSize, total);
    }

    public ActivityRegistrationPage pageAdminContract(Long activityId, Integer status, int page, int pageSize) {
        authorization.requireActivityRegistrationRead(AdminStpUtil.STP_LOGIC.getLoginIdAsLong());

        ActivityRegistrationRecords.validateStatus(status);
        require(page >= 1 && pageSize >= 1 && pageSize <= 100, "分页参数不合法");
        Activity activity = activityMapper.selectRegistrationActivity(activityId);
        require(activity != null, "活动不存在");
        if (!forms.hasPlatformForm(activity)) {
            return new ActivityRegistrationPage(List.of(), page, pageSize, 0);
        }
        long offset = Math.multiplyExact((long) page - 1L, pageSize);
        var rows = registrationMapper.pageContract(activityId, status, offset, pageSize);
        List<ActivityRegistrationDetails> items = rows.isEmpty() ? List.of()
                : records.adminDetails(rows, parse(activity.getFormSchema()));
        return new ActivityRegistrationPage(items, page, pageSize,
                registrationMapper.countContract(activityId, status));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ActivityRegistrationDetails getAdminContract(long operator, Long activityId, Long registrationId) {
        authorization.requireActivityRegistrationRead(operator);
        Activity activity = activityMapper.selectRegistrationActivity(activityId);
        if (activity == null || !forms.hasPlatformForm(activity))
            throw ContractProblemException.notFound("资源不存在");
        ActivityRegistration row = registrationMapper.findAdminContract(activityId, registrationId);
        if (row == null)
            throw ContractProblemException.notFound("资源不存在");
        return records.adminDetails(List.of(row), parse(activity.getFormSchema())).get(0);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public byte[] exportXlsx(Long activityId, Integer status) {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "ACTIVITY", AuthorizationPermissions.ACTIVITY_REGISTRATION_EXPORT);

        ActivityRegistrationRecords.validateStatus(status);
        // Registration writes and form edits take the same activity lock, so schema and rows form one snapshot.
        Activity activity = forms.lockVisible(activityId);
        long rowCount = registrationMapper.countContract(activityId, status);
        if (rowCount > ActivityRegistrationExport.MAX_DATA_ROWS) {
            throw new IllegalStateException(
                    "活动报名 XLSX 超过工作表行数上限: activityId=" + activityId + ", rows=" + rowCount);
        }
        List<ActivityRegistration> rows = registrationMapper.exportContract(activityId, status);
        if (rows.size() != rowCount) {
            throw new IllegalStateException(
                    "活动报名 XLSX 快照行数不一致: activityId=" + activityId
                            + ", expected=" + rowCount + ", actual=" + rows.size());
        }
        return ActivityRegistrationExport.xlsx(activity.getFormVersion(), parseFrozenSchema(activity), rows);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public byte[] exportCsv(Long activityId, Integer status) {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "ACTIVITY", AuthorizationPermissions.ACTIVITY_REGISTRATION_EXPORT);

        ActivityRegistrationRecords.validateStatus(status);
        Activity activity = forms.lockVisible(activityId);
        if (!forms.hasPlatformForm(activity)) {
            return ActivityRegistrationExport.csv(null, List.of());
        }
        return ActivityRegistrationExport.csv(parse(activity.getFormSchema()),
                registrationMapper.exportContract(activityId, status));
    }

    private JsonNode parseFrozenSchema(Activity activity) {
        if (activity.getFormVersion() == null) return null;
        if (activity.getFormSchema() == null) {
            throw new IllegalStateException(
                    "已冻结报名表单缺少定义: activityId=" + activity.getId()
                            + ", formVersion=" + activity.getFormVersion());
        }
        try {
            JsonNode schema = parse(activity.getFormSchema());
            ActivityFormPolicy.schema(schema);
            return schema;
        } catch (RuntimeException exception) {
            throw new IllegalStateException(
                    "无法读取冻结报名表单: activityId=" + activity.getId()
                            + ", formVersion=" + activity.getFormVersion(), exception);
        }
    }
}
