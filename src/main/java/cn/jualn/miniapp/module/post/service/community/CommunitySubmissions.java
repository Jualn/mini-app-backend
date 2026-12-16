package cn.jualn.miniapp.module.post.service.community;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.mapper.PostCommunityMapper;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HexFormat;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Shared acceptance for posts, growth records and comments. The caller owns the write transaction. */
@Service
@RequiredArgsConstructor
public class CommunitySubmissions {
    private final PostCommunityMapper community;
    private final ObjectMapper json;

    /** Joins the caller transaction; the unique key serializes simultaneous requests. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Long intent(String operation, String key, String hash, Supplier<Long> create) {
        long actor = UserContext.requireUserId();
        validateKey(key);
        if (key == null) return create.get();
        community.reserve(actor, operation, key, hash);
        var old = community.lockReceipt(actor, operation, key);
        if ("GROWTH".equals(operation) && !hash.equals(old.fingerprint())) {
            throw GrowthProblems.problem(HttpStatus.CONFLICT, "growth-idempotency-conflict");
        }
        requireSameFingerprint(old.fingerprint(), hash);
        if (old.targetId() != null) return old.targetId();
        long id = create.get();
        if (community.complete(actor, operation, key, id) != 1) throw new IllegalStateException("Creation receipt changed");
        return id;
    }

    public record CreationReceipt(String fingerprint, Long targetId) { }

    public CreationReceipt creationReceipt(String operation, String key) {
        validateKey(key);
        var receipt = community.receipt(UserContext.requireUserId(), operation, key);
        return receipt == null ? null : new CreationReceipt(receipt.fingerprint(), receipt.targetId());
    }

    public String fingerprint(Object value) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(json.writeValueAsBytes(value)));
        } catch (java.security.GeneralSecurityException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static void requireSameFingerprint(String previous, String hash) {
        if (!hash.equals(previous)) {
            throw ContractProblemException.conflict("idempotency-key-reused", "Key already belongs to another request");
        }
    }

    public static void validateKey(String key) {
        if (key != null && (key.isBlank() || key.length() > 128)) {
            throw PostProblems.invalid("Idempotency-Key", "INVALID_VALUE", "Invalid intent key");
        }
    }
}
