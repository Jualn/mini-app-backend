package cn.jualn.miniapp.module.activity.model.registration;

import com.fasterxml.jackson.databind.JsonNode;

public record ActivityRegistrationForm(Long activityId,
                             String formVersion,
                             JsonNode formSchema,
                             Integer registrationLimit,
                             long submittedCount,
                             boolean frozen,
                             boolean enabled,
                             String registrationStatus) {
}
