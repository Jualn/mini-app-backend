package cn.jualn.miniapp.module.search.service.index;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.activity.model.query.ActivitySearchDocument;
import cn.jualn.miniapp.module.post.api.PostSearchDocument;
import cn.jualn.miniapp.module.post.model.PostStatus;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Objects;

/** Legacy index encoding retained for compatibility checks. No active writer is registered. */
@RequiredArgsConstructor
class SearchIndex {
    private final SearchDocMapper searchDocMapper;

    void syncPost(PostSearchDocument post) {
        if (post == null || post.getId() == null) {
            return;
        }

        int status = isSearchablePost(post.getStatus(), post.getAuditStatus()) ? 1 : 0;
        searchDocMapper.upsert(
                TargetType.POST.getCode(),
                post.getId(),
                postText(post.getContent()),
                status,
                normalizePublishedAt(post.getPublishedAt())
        );
    }

    void syncActivity(ActivitySearchDocument activity) {
        if (activity == null || activity.getId() == null) {
            return;
        }
        int status = Integer.valueOf(1).equals(activity.getPublishStatus()) ? 1 : 0;
        searchDocMapper.upsert(
                TargetType.ACTIVITY.getCode(),
                activity.getId(),
                activityText(activity.getTitle(), activity.getLocation(), activity.getSummary()),
                status,
                normalizePublishedAt(activity.getPublishedAt())
        );
    }

    void removeByTarget(TargetType targetType, Long targetId) {
        if (targetType == null || targetId == null) {
            return;
        }
        searchDocMapper.deleteByTarget(targetType.getCode(), targetId);
    }

    private boolean isSearchablePost(PostStatus postStatus, AuditStatus auditStatus) {
        return Objects.equals(postStatus, PostStatus.PUBLISHED)
                && Objects.equals(auditStatus, AuditStatus.PASS);
    }

    static String postText(String content) {
        return left(content, 300);
    }

    static String activityText(String title, String location, String summary) {
        location = StringUtils.hasText(location) ? location.trim() : "";
        String content = left(summary, 300);
        StringBuilder builder = new StringBuilder();
        if (StringUtils.hasText(title)) {
            builder.append(title.trim());
        }
        if (StringUtils.hasText(location)) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(location);
        }
        if (StringUtils.hasText(content)) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(content);
        }
        return builder.toString();
    }

    private static String left(String value, int maxLen) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private LocalDateTime normalizePublishedAt(LocalDateTime publishedAt) {
        return publishedAt == null ? LocalDateTime.now(TimeConfig.BUSINESS_ZONE) : publishedAt;
    }
}
