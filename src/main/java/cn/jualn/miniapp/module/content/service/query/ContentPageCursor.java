package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.content.mapper.AdminContentListRow;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;

/** Existing cursors bind the actor and the ordered filter list, including its null entries. */
record ContentPageCursor(LocalDateTime updatedAt, Long metric, String type, Long id) {
    static String binding(ContentPageQuery query, String keyword, String sort, long actor) {
        String value = Arrays.asList(actor, keyword, query.getType(), query.getStatus(), query.getFeature(),
                sort, query.getPostType(), query.getCategoryId(), query.getTopicId(), query.getGrowthType(),
                query.getGrowthOrganizationId()).toString();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    static String encode(AdminContentListRow row, String sort, String binding) {
        long metric = "most-viewed".equals(sort)
                ? valueOrZero(row.getViewCount())
                : "most-reported".equals(sort) ? valueOrZero(row.getReportCount()) : 0L;
        String value = String.join("|", binding, row.getUpdatedAt().toString(), Long.toString(metric),
                row.getType(), row.getId().toString());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    static ContentPageCursor decode(String encoded, String binding) {
        if (!StringUtils.hasText(encoded)) {
            return new ContentPageCursor(null, null, null, null);
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|", -1);
            if (parts.length != 5 || !binding.equals(parts[0])) {
                throw new IllegalArgumentException("cursor mismatch");
            }
            return new ContentPageCursor(LocalDateTime.parse(parts[1]), Long.parseLong(parts[2]),
                    parts[3], Long.parseLong(parts[4]));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new ContractProblemException(HttpStatus.BAD_REQUEST, "/problems/invalid-cursor", "Invalid cursor");
        }
    }

    private static long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }
}
