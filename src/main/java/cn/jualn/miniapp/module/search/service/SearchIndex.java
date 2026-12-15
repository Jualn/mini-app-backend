package cn.jualn.miniapp.module.search.service;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.activity.model.query.ActivitySearchBO;
import cn.jualn.miniapp.module.post.bo.PostSearchBO;
import cn.jualn.miniapp.module.post.enums.PostStatus;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import cn.jualn.miniapp.module.audit.enums.AuditStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Objects;

/** Compatibility writes for legacy index documents; query visibility is checked separately. */
@Service
@RequiredArgsConstructor
class SearchIndex {
    private final SearchDocMapper searchDocMapper;

    void syncPost(PostSearchBO post) {
        if (post == null || post.getId() == null) {
            return;
        }

        int status = isSearchablePost(post.getStatus(), post.getAuditStatus()) ? 1 : 0;
        searchDocMapper.upsert(
                TargetType.POST.getCode(),
                post.getId(),
                buildPostSearchText(post.getContent()),
                status,
                normalizePublishedAt(post.getPublishedAt())
        );
    }

    void syncActivity(ActivitySearchBO activity) {
        if (activity == null || activity.getId() == null) {
            return;
        }
        int status = Integer.valueOf(1).equals(activity.getPublishStatus()) ? 1 : 0;
        searchDocMapper.upsert(
                TargetType.ACTIVITY.getCode(),
                activity.getId(),
                buildActivitySearchText(activity),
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

    private String buildPostSearchText(String content) {
        return left(content, 300);
    }

    private String buildActivitySearchText(ActivitySearchBO activity) {
        String location = StringUtils.hasText(activity.getLocation()) ? activity.getLocation().trim() : "";
        String content = left(activity.getSummary(), 300);
        StringBuilder builder = new StringBuilder();
        if (StringUtils.hasText(activity.getTitle())) {
            builder.append(activity.getTitle().trim());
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

    private String left(String value, int maxLen) {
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
