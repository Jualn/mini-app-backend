package cn.jualn.miniapp.module.activity.service.registration;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.entity.ActivityRegistration;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityRegistrationMapper;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.parse;

/** Authorized exports of a registration snapshot and its frozen form. */
@Service
@RequiredArgsConstructor
public class ActivityRegistrationReports {
    private final CurrentAuthorization authorization;
    private final ActivityMapper activityMapper;
    private final ActivityRegistrationMapper registrationMapper;
    private final ActivityVisibility visibility;

    @Transactional(rollbackFor = Exception.class, isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public byte[] exportXlsx(Long activityId, Integer status) {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "ACTIVITY", AuthorizationPermissions.ACTIVITY_REGISTRATION_EXPORT);

        ActivityRegistrationServiceImpl.filterContract(status);
        // Registration writes and form edits take the same activity lock, so schema and rows form one snapshot.
        Activity activity = ActivityRegistrationServiceImpl.lockRegistration(activityMapper, visibility, activityId);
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

    @Transactional(rollbackFor = Exception.class, isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public byte[] exportCsv(Long activityId, Integer status) {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "ACTIVITY", AuthorizationPermissions.ACTIVITY_REGISTRATION_EXPORT);

        ActivityRegistrationServiceImpl.filterContract(status);
        Activity activity = ActivityRegistrationServiceImpl.lockRegistration(activityMapper, visibility, activityId);
        if (!ActivityRegistrationServiceImpl.platform(activity.getRegistrationMode()) || activity.getFormSchema() == null) {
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
