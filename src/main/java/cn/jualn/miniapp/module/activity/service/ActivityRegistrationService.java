package cn.jualn.miniapp.module.activity.service;

import cn.jualn.miniapp.module.activity.bo.RegistrationVersionBO;

import cn.jualn.miniapp.module.activity.bo.ActivityRegistrationPageBO;
import cn.jualn.miniapp.module.activity.bo.ActivityFormBO;
import cn.jualn.miniapp.module.activity.bo.ActivityRegistrationBO;
import cn.jualn.miniapp.module.activity.bo.ActivityRegistrationWriteBO;
import cn.jualn.miniapp.module.activity.bo.ActivityRegistrationContractPageBO;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collection;
import java.util.Map;

public interface ActivityRegistrationService {
    ActivityFormBO getForm(Long activityId);
    ActivityFormBO getAdminForm(Long activityId);
    ActivityRegistrationBO submit(Long activityId, JsonNode formData);
    default ActivityRegistrationWriteBO submitContract(Long activityId, String formVersion, JsonNode answers, RegistrationVersionBO expectedVersion) {
        return submitContract(activityId,formVersion,answers,expectedVersion,null);
    }
    ActivityRegistrationWriteBO submitContract(Long activityId, String formVersion, JsonNode answers, RegistrationVersionBO expectedVersion, String sessionId);
    default ActivityRegistrationBO replaceMineContract(Long activityId, String formVersion, JsonNode answers, RegistrationVersionBO expectedVersion) {
        return replaceMineContract(activityId,formVersion,answers,expectedVersion,null);
    }
    ActivityRegistrationBO replaceMineContract(Long activityId, String formVersion, JsonNode answers, RegistrationVersionBO expectedVersion, String sessionId);
    ActivityRegistrationBO cancelMineContract(Long activityId, RegistrationVersionBO expectedVersion);
    cn.jualn.miniapp.module.activity.bo.MyActivityRegistrationPageBO pageMine(String cursor, Integer status, int pageSize);
    ActivityRegistrationBO getMine(Long activityId);
    void cancelMine(Long activityId);
    ActivityRegistrationPageBO pageAdmin(Long activityId, Integer status, String cursor, int pageSize);
    cn.jualn.miniapp.module.activity.bo.ActivityRegistrationCandidatePageBO pageCandidates(long operator, String q, int page, int pageSize);
    ActivityRegistrationContractPageBO pageAdminContract(Long activityId, Integer status, int page, int pageSize);
    ActivityRegistrationBO getAdminRegistration(Long activityId, Long registrationId);
    void invalidate(Long activityId, Long registrationId, String reason);
    ActivityRegistrationBO invalidateContract(Long activityId, Long registrationId, String reason, RegistrationVersionBO expected);
    byte[] exportXlsx(Long activityId, Integer status);
    byte[] exportCsv(Long activityId, Integer status);
    Map<Long, Long> countSubmittedByActivityIds(Collection<Long> activityIds);
    /** Caller holds activity row lock; this service owns registration facts. */
    void validateFormChange(Long activityId, String oldSchema, String newSchema, Integer newLimit,
            Integer oldMode, Integer newMode, Integer participantMode);
}
