package cn.jualn.miniapp.module.post.service.community;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.service.community.CommunityPost.Lifecycle;
import java.time.LocalDateTime;
import java.util.Objects;

/** Stored lifecycle at a fixed instant, before the owner adds live safety evidence. */
public final class PostLifecycle {
    private PostLifecycle() { }

    public static Lifecycle current(Post p, LocalDateTime now) {
        boolean deleted = p.getDeletedAt() != null;
        boolean hidden = Boolean.TRUE.equals(p.getAdminHidden());
        String safety = Integer.valueOf(1).equals(p.getAuditStatus()) ? "PASSED" : Integer.valueOf(2).equals(p.getAuditStatus()) ? "REJECTED" : Integer.valueOf(1).equals(p.getStatus()) ? "REVIEW_REQUIRED" : "CHECKING";
        boolean passed = "PASSED".equals(safety) && Integer.valueOf(2).equals(p.getStatus());
        boolean temporary = Boolean.TRUE.equals(p.getCommunityVersion()) && "CHECKING".equals(safety)
                && Integer.valueOf(2).equals(p.getStatus()) && p.getTemporaryVisibleUntil() != null && now.isBefore(p.getTemporaryVisibleUntil());
        String visibility = deleted || hidden ? "PRIVATE" : passed ? "PUBLIC" : temporary ? "TEMPORARY" : "PRIVATE";
        String version = p.getId() + ":" + Objects.requireNonNullElse(p.getAuditRevision(), 0L);
        LocalDateTime accepted = p.getAcceptedAt() != null ? p.getAcceptedAt() : p.getCreatedAt() != null ? p.getCreatedAt() : p.getPublishedAt();
        return new Lifecycle(PlatformTime.toApi(accepted), version, "PRIVATE".equals(visibility) ? null : version,
                visibility, safety, deleted, hidden, temporary ? PlatformTime.toApi(p.getTemporaryVisibleUntil()) : null);
    }
}
