package cn.jualn.miniapp.module.authorization.service.evidence;

import cn.jualn.miniapp.common.time.PlatformTime;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

/** Legacy seconds and microseconds remain valid for immutable authorization evidence. */
final class RbacJson extends JsonDeserializer<LocalDateTime> {
    @Override
    public LocalDateTime deserialize(JsonParser p, DeserializationContext c) throws IOException {
        String value = p.getText();
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException oldFormat) {
            // Existing v1 internal snapshots used the application's legacy seconds representation.
            return LocalDateTime.parse(value, PlatformTime.FORMAT_LEGACY);
        }
    }
}
