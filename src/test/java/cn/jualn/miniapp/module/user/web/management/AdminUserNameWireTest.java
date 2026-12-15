package cn.jualn.miniapp.module.user.web.management;

import cn.jualn.miniapp.common.web.AdminNamesVO;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.user.service.management.AdminUserName;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdminUserNameWireTest {
    @Test
    void keepsReadyNullHiddenNamesAndSafePerAccountFailuresDistinct() throws Exception {
        var converter = new AdminUserConverter();
        var json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
        var requested = List.of(
                new AdminUserName("42", AdminUserName.Outcome.READABLE, null),
                new AdminUserName("opaque-missing", AdminUserName.Outcome.UNAVAILABLE, null),
                new AdminUserName("43", AdminUserName.Outcome.DEPENDENCY_FAILURE, null),
                new AdminUserName("44", AdminUserName.Outcome.INTERNAL_FAILURE, null));
        JsonNode body = json.valueToTree(new AdminNamesVO.Users(Instant.parse("2026-12-15T12:00:00Z"),
                requested.stream().map(converter::toNameItem).toList()));

        assertEquals(json.readTree("""
                [
                  {"userId":"42","status":"READY","name":null},
                  {"userId":"opaque-missing","status":"UNAVAILABLE"},
                  {"userId":"43","status":"ERROR","problem":{"type":"/problems/service-unavailable","status":503,"title":"Read unavailable"}},
                  {"userId":"44","status":"ERROR","problem":{"type":"/problems/internal-error","status":500,"title":"Read failed"}}
                ]
                """), body.path("items"));
    }
}
