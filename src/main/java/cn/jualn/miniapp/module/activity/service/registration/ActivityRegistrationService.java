package cn.jualn.miniapp.module.activity.service.registration;

import cn.jualn.miniapp.module.activity.model.registration.RegistrationVersionCondition;

import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationPageBO;
import cn.jualn.miniapp.module.activity.model.registration.ActivityFormBO;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationBO;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationWriteResult;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationContractPageBO;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collection;
import java.util.Map;

public interface ActivityRegistrationService {
    ActivityFormBO getForm(Long activityId);
    ActivityFormBO getAdminForm(Long activityId);
    ActivityRegistrationBO submit(Long activityId, JsonNode formData);
    default ActivityRegistrationWriteResult submitContract(Long activityId, String formVersion, JsonNode answers, RegistrationVersionCondition expectedVersion) {
        return submitContract(activityId,formVersion,answers,expectedVersion,null);
    }
    ActivityRegistrationWriteResult submitContract(Long activityId, String formVersion, JsonNode answers, RegistrationVersionCondition expectedVersion, String sessionId);
    default ActivityRegistrationBO replaceMineContract(Long activityId, String formVersion, JsonNode answers, RegistrationVersionCondition expectedVersion) {
        return replaceMineContract(activityId,formVersion,answers,expectedVersion,null);
    }
    ActivityRegistrationBO replaceMineContract(Long activityId, String formVersion, JsonNode answers, RegistrationVersionCondition expectedVersion, String sessionId);
    ActivityRegistrationBO cancelMineContract(Long activityId, RegistrationVersionCondition expectedVersion);
    cn.jualn.miniapp.module.activity.model.registration.MyActivityRegistrationPageBO pageMine(String cursor, Integer status, int pageSize);
    ActivityRegistrationBO getMine(Long activityId);
    void cancelMine(Long activityId);
    ActivityRegistrationPageBO pageAdmin(Long activityId, Integer status, String cursor, int pageSize);
    cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationCandidates pageCandidates(long operator, String q, int page, int pageSize);
    ActivityRegistrationContractPageBO pageAdminContract(Long activityId, Integer status, int page, int pageSize);
    ActivityRegistrationBO getAdminRegistration(Long activityId, Long registrationId);
    void invalidate(Long activityId, Long registrationId, String reason);
    ActivityRegistrationBO invalidateContract(Long activityId, Long registrationId, String reason, RegistrationVersionCondition expected);
    Map<Long, Long> countSubmittedByActivityIds(Collection<Long> activityIds);
    /** Caller holds activity row lock; this service owns registration facts. */
    void validateFormChange(Long activityId, String oldSchema, String newSchema, Integer newLimit,
            Integer oldMode, Integer newMode, Integer participantMode);
}
