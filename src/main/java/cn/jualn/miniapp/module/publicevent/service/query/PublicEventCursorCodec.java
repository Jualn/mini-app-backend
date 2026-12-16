package cn.jualn.miniapp.module.publicevent.service.query;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import org.springframework.http.HttpStatus;

/** Opaque PublicEvent cursor bound to the filters and sort used to create it. */
final class PublicEventCursorCodec {
    private static final String VERSION = "v1";
    private static final String SORT = "-publishedAt";
    private static final String INVALID = "分页游标无效或与过滤、排序条件不匹配";

    private PublicEventCursorCodec() {}

    static String encode(PublicEventListQuery query, Long id) {
        if (id == null) return null;
        String raw = String.join("|", VERSION, id.toString(), fingerprint(query));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    static Long decode(PublicEventListQuery query) {
        String encoded = query.getCursor();
        if (encoded == null) return null;
        if (encoded.isBlank()) throw invalidCursor();
        try {
            String raw = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", -1);
            long id = parts.length == 3 ? Long.parseLong(parts[1]) : -1;
            if (parts.length != 3 || !VERSION.equals(parts[0]) || id <= 0
                    || !fingerprint(query).equals(parts[2])) throw new IllegalArgumentException("cursor mismatch");
            return id;
        } catch (IllegalArgumentException exception) { throw invalidCursor(); }
    }

    private static String fingerprint(PublicEventListQuery query) {
        String canonical = String.join("\n", SORT, value(query.getKeyword()),
                value(query.getEventType()), value(query.getLifecycleStatus()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 is unavailable", impossible); }
    }

    private static String value(Object value) { return value == null ? "" : value.toString(); }
    private static ContractProblemException invalidCursor() {
        return new ContractProblemException(HttpStatus.BAD_REQUEST,
                "/problems/invalid-cursor", INVALID);
    }
}
