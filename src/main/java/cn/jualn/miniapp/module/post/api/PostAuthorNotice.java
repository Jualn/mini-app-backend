package cn.jualn.miniapp.module.post.api;

import java.time.OffsetDateTime;

/** Author-only explanation shared by post and comment submissions. Never an access decision. */
public record PostAuthorNotice(String code, String message, OffsetDateTime occurredAt) {
    public static PostAuthorNotice forSafety(String safety, boolean hidden, OffsetDateTime at) {
        if (hidden) return new PostAuthorNotice("ADMIN_HIDDEN", "内容已由管理员隐藏，可查看处理结果或主动删除。", at);
        return switch (safety) {
            case "CHECKING" -> new PostAuthorNotice("CHECKING", "内容正在进行安全检查。", at);
            case "REJECTED" -> new PostAuthorNotice("CHECK_REJECTED", "内容未通过安全检查，请修改后重新提交。", at);
            case "REVIEW_REQUIRED" -> new PostAuthorNotice("REVIEW_REQUIRED", "内容需要安全复核。", at);
            case "CHECK_FAILED" -> new PostAuthorNotice("CHECK_UNAVAILABLE", "安全检查未能确认，请稍后核对或重新提交。", at);
            default -> null;
        };
    }
}
