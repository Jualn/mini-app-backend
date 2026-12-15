package cn.jualn.miniapp.module.post.service.community;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.mapper.PostCommunityMapper;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.post.service.community.CommunityPost.Notice;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import cn.jualn.miniapp.module.user.service.UserAccountService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Shared acceptance for posts, growth records and comments. The caller owns the write transaction. */
@Service
@RequiredArgsConstructor
public class CommunitySubmissions {
    private final PostCommunityMapper community;
    private final UserAccountService accounts;
    private final ObjectMapper json;

    /** Joins the caller transaction; the unique key serializes simultaneous requests. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Long intent(String operation, String key, String hash, Supplier<Long> create) {
        long actor = actor();
        validateKey(key);
        if (key == null) return create.get();
        community.reserve(actor, operation, key, hash);
        var old = community.lockReceipt(actor, operation, key);
        if ("GROWTH".equals(operation) && !hash.equals(old.fingerprint())) {
            throw GrowthProblems.problem(HttpStatus.CONFLICT, "growth-idempotency-conflict");
        }
        same(old, hash);
        if (old.targetId() != null) return old.targetId();
        long id = create.get();
        if (community.complete(actor, operation, key, id) != 1) throw new IllegalStateException("Creation receipt changed");
        return id;
    }

    public record CreationReceipt(String fingerprint, Long targetId) { }

    public CreationReceipt creationReceipt(String operation, String key) {
        validateKey(key);
        var receipt = community.receipt(actor(), operation, key);
        return receipt == null ? null : new CreationReceipt(receipt.fingerprint(), receipt.targetId());
    }

    public static Notice notice(String safety,boolean hidden,OffsetDateTime at) {
        if(hidden)return new Notice("ADMIN_HIDDEN","内容已由管理员隐藏，可查看处理结果或主动删除。",at);
        return switch(safety) {
            case "CHECKING" -> new Notice("CHECKING","内容正在进行安全检查。",at);
            case "REJECTED" -> new Notice("CHECK_REJECTED","内容未通过安全检查，请修改后重新提交。",at);
            case "REVIEW_REQUIRED" -> new Notice("REVIEW_REQUIRED","内容需要安全复核。",at);
            case "CHECK_FAILED" -> new Notice("CHECK_UNAVAILABLE","安全检查未能确认，请稍后核对或重新提交。",at);
            default -> null;
        };
    }

    public String fingerprint(Object value) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(json.writeValueAsBytes(value)));
        } catch (java.security.GeneralSecurityException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    void same(PostCommunityMapper.Receipt receipt, String hash) {
        if (!hash.equals(receipt.fingerprint())) {
            throw ContractProblemException.conflict("idempotency-key-reused", "Key already belongs to another request");
        }
    }

    public static void validateKey(String key) {
        if (key != null && (key.isBlank() || key.length() > 128)) {
            throw PostProblems.invalid("Idempotency-Key", "INVALID_VALUE", "Invalid intent key");
        }
    }

    public PostWritePermission writePermission() {
        Long actor = UserContext.getUserId();
        return actor != null && canWrite(actor) ? PostWritePermission.allowed() : PostWritePermission.denied("NOT_AUTHORIZED");
    }

    boolean canWrite(long actor) {
        var status = accounts.getUserAuthInfo(actor).getStatus();
        return status != UserStatus.MUTED && status != UserStatus.BANNED;
    }

    public static long actor() {
        Long actor = UserContext.getUserId();
        if (actor == null) throw ContractProblemException.unauthorized("未登录或Token已过期");
        return actor;
    }

    public static void typeFilter(String type) {
        if (!Set.of("NORMAL", "MENTOR_QA", "ALL").contains(type)) {
            throw PostProblems.invalid("postType", "INVALID_VALUE", "Unsupported type");
        }
    }

    public static void size(int size) {
        if (size < 1 || size > 50) throw PostProblems.invalid("pageSize", "INVALID_VALUE", "Use pageSize 1..50");
    }

    public static LocalDateTime now() { return LocalDateTime.now(TimeConfig.BUSINESS_ZONE); }
    public static OffsetDateTime offset(LocalDateTime time) { return PlatformTime.toApi(time); }
}
