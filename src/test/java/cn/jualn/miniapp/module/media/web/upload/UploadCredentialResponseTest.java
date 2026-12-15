package cn.jualn.miniapp.module.media.web.upload;

import cn.jualn.miniapp.module.media.service.upload.MediaUploadCredentials;
import cn.jualn.miniapp.module.media.service.upload.UploadGrants;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.third.cos.dto.CosUploadCredentialDTO;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UploadCredentialResponseTest {
    @Test void publicUploadRetainsEveryProviderFieldWithoutSharingMutableKeys() throws Exception {
        var json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
        var keys = new ArrayList<>(List.of("test/2", "test/1"));
        var credential = CosUploadCredentialDTO.builder().bucket("test-bucket").region("test-region")
                .objectKeys(keys).tmpSecretId("synthetic-id").tmpSecretKey("synthetic-key")
                .sessionToken("synthetic-token").expiredTime(1748232010L)
                .expireAt(LocalDateTime.of(2025, 5, 26, 12, 0, 10)).build();
        var original = json.writeValueAsString(credential);
        var grant = UploadGrants.from(credential);
        keys.clear();
        assertThrows(UnsupportedOperationException.class, () -> grant.objectKeys().clear());
        var service = mock(MediaUploadCredentials.class);
        var request = new MediaUploadCredentialRequest();
        request.setTargetType(TargetType.POST);
        request.setFileNames(List.of("a.jpg", "b.jpg"));
        when(service.generateUploadCredential(TargetType.POST, request.getFileNames())).thenReturn(grant);
        var response = new MediaController(service).getUploadCredential(request);
        assertEquals("no-store", response.getHeaders().getCacheControl());
        assertEquals(original, json.writeValueAsString(response.getBody()));
        assertEquals("{\"code\":200,\"data\":" + original + "}",
                json.writeValueAsString(new AdminMediaController.OfficialUploadResponse(200, response.getBody())));
        assertFalse(grant.toString().contains("synthetic"));
        assertFalse(response.getBody().toString().contains("synthetic"));
    }
}
