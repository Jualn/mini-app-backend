package cn.jualn.miniapp.module.content;

import cn.jualn.miniapp.module.audit.web.review.AdminReviewItemResponse;
import cn.jualn.miniapp.module.content.web.AdminContentItemResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ContentManagementTargetProjectionTest {
    @Test void optionalGrowthAndPlatformOrganizationStayAbsentWithTheProductionNullPolicy() {
        var json=new ObjectMapper().findAndRegisterModules().setSerializationInclusion(JsonInclude.Include.ALWAYS);
        var content=new AdminContentItemResponse();
        content.setManagementTarget(new AdminContentItemResponse.ManagementTarget("ACTIVITY",new AdminContentItemResponse.BusinessTarget("PLATFORM",null)));
        var first=json.valueToTree(content);assertFalse(first.has("growthRecord"));assertEquals("ACTIVITY",first.path("managementTarget").path("namespace").asText());assertFalse(first.path("managementTarget").path("businessTarget").has("organizationId"));
        var review=new AdminReviewItemResponse();review.setManagementTarget(new AdminReviewItemResponse.ManagementTarget("POST",new AdminReviewItemResponse.BusinessTarget("ORGANIZATION","fixed-org")));
        var second=json.valueToTree(review);assertFalse(second.has("growthRecord"));assertEquals("fixed-org",second.path("managementTarget").path("businessTarget").path("organizationId").asText());
    }
}
