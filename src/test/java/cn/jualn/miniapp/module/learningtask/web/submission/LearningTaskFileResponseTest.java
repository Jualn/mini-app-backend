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

    @Test
    void adminAccessExposesOnlyValidatedMetadataAndSelfKeepsExistingShape() {
        var json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
        var files = org.mockito.Mockito.mock(cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskFiles.class);
        var controller = new LearningTaskFileController(files);
        var view = new cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskFiles.AccessView(
                "https://private.invalid/synthetic", "2026-12-22T12:00:00Z", "VIDEO", "video/mp4", 209715200);
        org.mockito.Mockito.when(files.access(null, 42L, true)).thenReturn(view);
        org.mockito.Mockito.when(files.access(91L, 42L, false)).thenReturn(view);

        var admin = controller.adminAccess("42");
        var mine = controller.access("91", "42");
        JsonNode adminBody = json.valueToTree(admin.getBody());
        JsonNode mineBody = json.valueToTree(mine.getBody());
        assertEquals("no-store", admin.getHeaders().getCacheControl());
        assertEquals("no-store", mine.getHeaders().getCacheControl());
        assertEquals(5, adminBody.size());
        assertEquals("VIDEO", adminBody.path("kind").textValue());
        assertEquals("video/mp4", adminBody.path("contentType").textValue());
        assertEquals(209715200, adminBody.path("sizeBytes").intValue());
        assertEquals(2, mineBody.size());
        assertEquals(mineBody.path("url"), adminBody.path("url"));
        assertEquals(mineBody.path("expiresAt"), adminBody.path("expiresAt"));
        assertFalse(admin.getBody().toString().contains(view.url()));
        assertFalse(mine.getBody().toString().contains(view.url()));
        org.mockito.Mockito.verify(files).access(null, 42L, true);
        org.mockito.Mockito.verify(files).access(91L, 42L, false);
    }
}
