package cn.jualn.miniapp.module.learningtask.web.submission;

import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.media.service.learning.LearningMaterialService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LearningTaskFileResponseTest {
    @Test
    void keepsUnboundExpiryPresentOnlyBeforeBinding() {
        var json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
        String created = "2026-12-15T09:00:00Z";
        String expires = "2026-12-16T09:00:00Z";
        var pending = new LearningMaterialService.File("42", "91", "proof.pdf", "PDF",
                "application/pdf", 512, created, expires);
        var bound = new LearningMaterialService.File("42", "91", "proof.pdf", "PDF",
                "application/pdf", 512, created, null);

        JsonNode pendingBody = json.valueToTree(LearningTaskFileController.FileResponse.from(pending));
        JsonNode boundBody = json.valueToTree(LearningTaskFileController.FileResponse.from(bound));

        assertEquals(json.valueToTree(pending), pendingBody);
        assertEquals(json.valueToTree(bound), boundBody);
        assertEquals(expires, pendingBody.path("unboundExpiresAt").textValue());
        assertFalse(boundBody.has("unboundExpiresAt"));
        assertTrue(boundBody.path("sizeBytes").isIntegralNumber());
        assertEquals("42", boundBody.path("fileId").textValue());
    }
}
