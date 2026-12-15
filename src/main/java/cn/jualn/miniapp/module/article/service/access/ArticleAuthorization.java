package cn.jualn.miniapp.module.article.service.access;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Article capabilities use the canonical ARTICLE namespace and fresh primary-database decisions. */
@Component
@RequiredArgsConstructor
public class ArticleAuthorization {
    private final CurrentAuthorization current;

    public enum Capability { READ, CREATE, EDIT, PUBLISH, UNPUBLISH, CATEGORY_READ, CATEGORY_MANAGE,
        MEDIA_READ, MEDIA }

    public long require(Capability capability) {
        AdminStpUtil.STP_LOGIC.checkLogin();
        long operator = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        String permission = switch (capability) {
            case READ -> "article:read";
            case CREATE, EDIT -> "article:edit";
            case PUBLISH -> "article:publish";
            case UNPUBLISH -> "article:unpublish";
            case CATEGORY_READ -> "article-category:read";
            case CATEGORY_MANAGE -> "article-category:manage";
            case MEDIA_READ -> "media:read";
            case MEDIA -> "media:write";
        };
        current.requireArticle(operator, permission);
        return operator;
    }
}
