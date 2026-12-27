package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.common.exception.ContractProblemException.Violation;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.mapper.AdminContentListRow;
import cn.jualn.miniapp.module.content.mapper.AdminContentMapper;
import cn.jualn.miniapp.module.content.model.ManagementTarget;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class AdminContentPages {
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;

    private final CurrentAuthorization authorization;
    private final GrowthRecordAccess growthAccess;
    private final GrowthManagementTargets targets;
    private final AdminContentMapper mapper;
    private final PostOrganizationService organization;
    private final ContentItems projection;

    public AdminContentPage pageContents(ContentPageQuery query) {
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        var decision = authorization.current(actor);
        var filters = query == null ? ContentPageQuery.builder().build() : query;
        var scope = ContentPageScope.resolve(filters, decision, growthAccess);
        int pageSize = normalizePageSize(filters.getPageSize());
        String sort = StringUtils.hasText(filters.getSort()) ? filters.getSort() : "latest";
        validatePostFilters(filters);
        String keyword = StringUtils.hasText(filters.getKeyword()) ? filters.getKeyword().trim() : null;
        String binding = ContentPageCursor.binding(filters, keyword, sort, actor);
        var cursor = ContentPageCursor.decode(filters.getCursor(), binding);
        var rows = selectPage(filters, scope, keyword, sort, cursor, pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }

        var items = projection.items(rows);
        resolveTargets(items, scope, decision);
        AdminCommentContexts.attach(mapper, decision, items);
        attachPostOrganization(items, rows);
        return AdminContentPage.builder()
                .items(items)
                .summary(summary(filters, scope))
                .hasMore(hasMore)
                .nextCursor(rows.isEmpty() ? null : ContentPageCursor.encode(rows.get(rows.size() - 1), sort, binding))
                .pageSize(pageSize)
                .build();
    }

    private void validatePostFilters(ContentPageQuery query) {
        boolean filtered = query.getPostType() != null || query.getCategoryId() != null || query.getTopicId() != null;
        if (filtered && !"post".equals(query.getType())) {
            throw ContractProblemException.validation(
                    new Violation("query", "/type", "INVALID_VALUE", "Post filters require type=post"));
        }
        if (query.getPostType() != null && !PostType.isCommunityCode(query.getPostType())) {
            throw ContractProblemException.validation(
                    new Violation("query", "/postType", "INVALID_VALUE", "Invalid post type"));
        }
        try {
            organization.validateFilter(query.getCategoryId(), query.getTopicId());
        } catch (ContractProblemException failure) {
            if (!Set.of("/problems/post-category-invalid", "/problems/post-topic-invalid").contains(failure.getType())) {
                throw failure;
            }
            String path = failure.getType().contains("category") ? "/categoryId" : "/topicId";
            throw ContractProblemException.validation(
                    new Violation("query", path, "INVALID_VALUE", "Unknown Post dictionary ID"));
        }
    }

    private List<AdminContentListRow> selectPage(ContentPageQuery query, ContentPageScope scope, String keyword,
                                                  String sort, ContentPageCursor cursor, int limit) {
        if (scope.growth()) {
            return mapper.selectGrowthPage(keyword, parseId(keyword), query.getType(), query.getStatus(),
                    query.getFeature(), sort, cursor.updatedAt(), cursor.metric(), cursor.type(), cursor.id(),
                    query.getPostType(), query.getCategoryId(), query.getTopicId(), query.getGrowthType(),
                    query.getGrowthOrganizationId(), scope.organizations(), limit, scope.namespaces());
        }
        return mapper.selectPage(keyword, parseId(keyword), query.getType(), query.getStatus(), query.getFeature(),
                sort, cursor.updatedAt(), cursor.metric(), cursor.type(), cursor.id(), query.getPostType(),
                query.getCategoryId(), query.getTopicId(), limit, scope.namespaces());
    }

    private void resolveTargets(List<AdminContentItem> items, ContentPageScope scope, Decision decision) {
        var locations = targets.locations(items.stream()
                .map(item -> new ManagementTarget.Reference(item.getType(), item.getId())).toList());
        for (var item : items) {
            var resolved = locations.get(item.getType() + ":" + item.getId());
            scope.checkTarget(resolved);
            item.setManagementTarget(resolved.target());
            item.setGrowthRecord(resolved.growth());
        }
        for (var item : items) {
            if (scope.growth()) {
                projection.restrictGrowthActions(item, decision);
            } else {
                ContentItems.restrictPlatformActions(item, decision);
            }
        }
    }

    private void attachPostOrganization(List<AdminContentItem> items, List<AdminContentListRow> rows) {
        var posts = rows.stream().filter(row -> "post".equals(row.getType())).toList();
        if (posts.isEmpty()) {
            return;
        }
        var dictionary = organization.project(posts.stream().map(AdminContentListRow::getId).toList(),
                posts.stream().map(AdminContentListRow::getCategoryId).filter(Objects::nonNull).distinct().toList());
        var byId = posts.stream().collect(Collectors.toMap(AdminContentListRow::getId, Function.identity()));
        for (var item : items) {
            if ("post".equals(item.getType())) {
                item.setPostOrganization(ContentItems.organization(byId.get(item.getId()), dictionary));
            }
        }
    }

    private AdminContentPage.Summary summary(ContentPageQuery query, ContentPageScope scope) {
        var row = scope.growth()
                ? mapper.selectGrowthSummary(query.getType(), query.getGrowthType(),
                        query.getGrowthOrganizationId(), scope.organizations())
                : mapper.selectScopedSummary(query.getType(), scope.namespaces());
        return AdminContentPage.Summary.builder()
                .published(row == null ? 0L : row.getPublished())
                .pending(row == null ? 0L : row.getPending())
                .reported(row == null ? 0L : row.getReported())
                .removedToday(row == null ? 0L : row.getRemovedToday())
                .build();
    }

    private int normalizePageSize(Integer pageSize) {
        return pageSize == null ? DEFAULT_PAGE_SIZE : Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);
    }

    private Long parseId(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
