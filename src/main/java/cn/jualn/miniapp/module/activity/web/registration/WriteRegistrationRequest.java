package cn.jualn.miniapp.module.activity.web.registration;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Complete answers for a published form; answer values are deliberately dynamic. */
public record WriteRegistrationRequest(
        @NotBlank @Size(max = 128) String formVersion,
        @NotNull JsonNode answers, @Size(min = 1, max = 128) String sessionId,
        @Size(max=100) java.util.List<@NotBlank @Size(max=128) String> availableSessionIds,
        @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) Integer maxSessions) {
}
