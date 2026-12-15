package cn.jualn.miniapp.module.authorization.service.evidence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.LocalDateTime;

/** Internal immutable evidence formats, never the application HTTP ObjectMapper. */
public final class RbacEvidenceCodec {
    private RbacEvidenceCodec() {}

    public static ObjectMapper mapper() {
        var time = new JavaTimeModule();
        time.addDeserializer(LocalDateTime.class, new RbacJson());
        return new ObjectMapper().registerModule(time).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
}
