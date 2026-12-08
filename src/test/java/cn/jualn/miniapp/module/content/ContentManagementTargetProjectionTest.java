package cn.jualn.miniapp.module.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import cn.jualn.miniapp.module.content.vo.admin.AdminContentListVO;
import cn.jualn.miniapp.module.audit.vo.admin.AdminReviewItemVO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ContentManagementTargetProjectionTest {
    @Test void optionalGrowthAndPlatformOrganizationStayAbsentWithTheProductionNullPolicy() {
        var json=new ObjectMapper().findAndRegisterModules().setSerializationInclusion(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS);
        var content=new AdminContentListVO();
        content.setManagementTarget(new AdminContentListVO.ManagementTarget("ACTIVITY",new AdminContentListVO.BusinessTarget("PLATFORM",null)));
        var first=json.valueToTree(content);assertFalse(first.has("growthRecord"));assertEquals("ACTIVITY",first.path("managementTarget").path("namespace").asText());assertFalse(first.path("managementTarget").path("businessTarget").has("organizationId"));
        var review=new AdminReviewItemVO();review.setManagementTarget(new AdminReviewItemVO.ManagementTarget("POST",new AdminReviewItemVO.BusinessTarget("ORGANIZATION","fixed-org")));
        var second=json.valueToTree(review);assertFalse(second.has("growthRecord"));assertEquals("fixed-org",second.path("managementTarget").path("businessTarget").path("organizationId").asText());
    }

    @Test void reviewRoundBusinessTargetKeepsOrganizationIdThroughTheConverter() {
        var json=new ObjectMapper().findAndRegisterModules().setSerializationInclusion(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS);
        var converter=new cn.jualn.miniapp.module.audit.converter.AdminReviewConverter();
        var organization=new cn.jualn.miniapp.module.audit.bo.AdminReviewItemBO();
        organization.setTaskId(1L);organization.setTargetId(30L);organization.setTargetType("post");organization.setStatus("pending");
        organization.setAuthor(new cn.jualn.miniapp.module.audit.bo.AdminReviewItemBO.Author());
        organization.setReview(new cn.jualn.miniapp.module.audit.bo.SafetyReviewProjection.Round("ver-1","post","POST",new cn.jualn.miniapp.module.audit.bo.SafetyReviewProjection.BusinessTarget("ORGANIZATION","fixed-org"),"initial","pending",null,null,null,null));
        var platform=new cn.jualn.miniapp.module.audit.bo.AdminReviewItemBO();
        platform.setTaskId(2L);platform.setTargetId(31L);platform.setTargetType("post");platform.setStatus("pending");
        platform.setAuthor(new cn.jualn.miniapp.module.audit.bo.AdminReviewItemBO.Author());
        platform.setReview(new cn.jualn.miniapp.module.audit.bo.SafetyReviewProjection.Round("ver-2","post","POST",new cn.jualn.miniapp.module.audit.bo.SafetyReviewProjection.BusinessTarget("PLATFORM"),"initial","pending",null,null,null,null));
        var page=converter.toPageVO(cn.jualn.miniapp.module.audit.bo.AdminReviewPageBO.builder()
                .items(java.util.List.of(organization,platform)).total(2L).hasMore(false).pageSize(20)
                .summary(cn.jualn.miniapp.module.audit.bo.AdminReviewPageBO.Summary.builder().pending(2L).highRisk(0L).todayCompleted(0L).oldestWaitingMinutes(0L).build())
                .build());
        var tree=json.valueToTree(page);
        var organizationTarget=tree.path("items").get(0).path("review").path("businessTarget");
        assertEquals("ORGANIZATION",organizationTarget.path("type").asText());
        assertEquals("fixed-org",organizationTarget.path("organizationId").asText());
        var platformTarget=tree.path("items").get(1).path("review").path("businessTarget");
        assertEquals("PLATFORM",platformTarget.path("type").asText());
        assertFalse(platformTarget.has("organizationId"));
    }
}
