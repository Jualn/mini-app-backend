package cn.jualn.miniapp.module.activity.web.registration;
import com.fasterxml.jackson.databind.JsonNode;
public record ActivityFormVO(Long activityId, JsonNode formSchema, Integer registrationLimit,
        long submittedCount, boolean frozen, boolean enabled, String registrationStatus) {}
