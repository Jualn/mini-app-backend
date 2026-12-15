package cn.jualn.miniapp.module.article.service;

import cn.jualn.miniapp.module.article.bo.*;
import cn.jualn.miniapp.module.article.entity.*;
import cn.jualn.miniapp.module.article.mapper.*;
import cn.jualn.miniapp.module.interact.service.InteractionStatisticsService;
import cn.jualn.miniapp.module.media.service.MediaQueries;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ArticleProjection {
    private final ArticleCategoryMapper categories;
    private final ArticlePublisherMapper publishers;
    private final ArticleOrganizationPolicy organizations;
    private final MediaQueries media;
    private final ObjectMapper json;
    private final InteractionStatisticsService interactionStatistics;

    ArticleStatisticsBO factStatistics(long id) {
        var value = ArticleWriter.require(interactionStatistics.counts(cn.jualn.miniapp.common.enums.TargetType.ARTICLE, List.of(id)).get(id));
        return new ArticleStatisticsBO(value.viewCount(), value.likeCount(), value.commentCount(), value.shareCount());
    }

    List<Long> sceneRoots(List<ArticleCategory> directory, String scene) {
        return directory.stream()
                .filter(c -> c.getParentId() == null && Boolean.TRUE.equals(c.getEnabled())
                        && ArticleStoredFields.scenes(c.getSceneCodes(), json).stream()
                        .anyMatch(code -> scene == null ? ArticleContentFields.SCENES.contains(code) : scene.equals(code)))
                .map(ArticleCategory::getId).sorted().toList();
    }

    boolean inScene(List<ArticleCategory> directory, List<Long> roots, Long categoryId) {
        return directory.stream().anyMatch(c -> c.getId().equals(categoryId)
                && (roots.contains(c.getId()) || roots.contains(c.getParentId())));
    }

    List<ArticleBO> summaries(List<Article> page) {
        if (page.isEmpty()) return List.of();
        Map<Long, ArticleCategory> categoryMap = new HashMap<>();
        categories.selectBatchIds(page.stream().map(Article::getCategoryId).distinct().toList()).forEach(c -> categoryMap.put(c.getId(), c));
        var covers = media.batchGetAttachments(page.stream().map(Article::getCoverAttachmentId).filter(Objects::nonNull).toList());
        var statistics = interactionStatistics.counts(cn.jualn.miniapp.common.enums.TargetType.ARTICLE, page.stream().map(Article::getId).toList());
        List<ArticleBO> results = new ArrayList<>();
        var publisherIds = page.stream().map(Article::getPublisherId).filter(Objects::nonNull).distinct().toList();
        Map<Long, ArticlePublisher> publisherMap = new HashMap<>();
        if (!publisherIds.isEmpty())
            publishers.selectBatchIds(publisherIds).forEach(p -> publisherMap.put(p.getId(), p));
        for (var a : page) {
            var counts = ArticleWriter.require(statistics.get(a.getId()));
            var cover = a.getCoverAttachmentId() == null ? List.<cn.jualn.miniapp.module.media.bo.MediaAttachmentBO>of() : List.of(ArticleWriter.require(covers.get(a.getCoverAttachmentId())));
            results.add(new ArticleBO(a.getId(), a.getTitle(), a.getSummary(), a.getCategoryId(), a.getPublisherId(), a.getCoverAttachmentId(), null, null,
                    Boolean.TRUE.equals(a.getCommentsEnabled()), a.getPublishStatus(), a.getRevision(), null, null, a.getCreatedAt(), a.getUpdatedAt(), a.getPublishedAt(), a.getLastPublishedAt(),
                    categoryBO(ArticleWriter.require(categoryMap.get(a.getCategoryId()))), effectiveOrganization(a) == null ? publisherBO(ArticleWriter.require(publisherMap.get(a.getPublisherId()))) : null, new ArticleStatisticsBO(counts.viewCount(), counts.likeCount(), counts.commentCount(), counts.shareCount()), cover, effectiveOrganization(a), effectiveOrganization(a) == null ? null : a.getPublisherNameSnapshot()));
        }
        return List.copyOf(results);
    }

    ArticleBO result(Article a, boolean publicRead, boolean detail) {
        var refs = publicRead ? media.listLinkedAttachments(cn.jualn.miniapp.common.enums.TargetType.ARTICLE, a.getId()) : List.<cn.jualn.miniapp.module.media.bo.MediaAttachmentBO>of();
        return new ArticleBO(a.getId(), a.getTitle(), a.getSummary(), a.getCategoryId(), a.getPublisherId(), a.getCoverAttachmentId(), detail ? body(a) : null, a.getPlainText(), Boolean.TRUE.equals(a.getCommentsEnabled()), a.getPublishStatus(), a.getRevision(), a.getCreatedBy(), a.getUpdatedBy(), a.getCreatedAt(), a.getUpdatedAt(), a.getPublishedAt(), a.getLastPublishedAt(),
                publicRead ? categoryBO(ArticleWriter.require(categories.selectById(a.getCategoryId()))) : null, publicRead && effectiveOrganization(a) == null ? publisherBO(ArticleWriter.require(publishers.selectById(a.getPublisherId()))) : null,
                publicRead ? factStatistics(a.getId()) : null, refs, effectiveOrganization(a), effectiveOrganization(a) == null ? null : a.getPublisherNameSnapshot(), ArticleStoredFields.files(a, json), ArticleStoredFields.read(a.getSource(), json), a.getDeletedAt(), a.getDeletedBy());
    }

    String effectiveOrganization(Article a) {
        boolean represented = a.getOrganizationRepresentation() != null ? a.getOrganizationRepresentation() : organizations.organizationRepresentation(a);
        if (!represented && a.getPublisherId() == null) throw ArticleOrganizationPolicy.unavailable();
        return represented ? a.getPublisherOrgId() : null;
    }

    com.fasterxml.jackson.databind.JsonNode body(Article a) {
        try {
            return json.readTree(a.getBody());
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Stored Article body is invalid", e);
        }
    }

    ArticleCategoryBO categoryBO(ArticleCategory a) {
        return new ArticleCategoryBO(a.getId(), a.getParentId(), a.getName(), a.getDisplayOrder(), Boolean.TRUE.equals(a.getEnabled()), a.getRevision(), a.getCreatedAt(), a.getUpdatedAt(), ArticleStoredFields.scenes(a.getSceneCodes(), json));
    }

    ArticlePublisherBO publisherBO(ArticlePublisher a) {
        return new ArticlePublisherBO(a.getId(), a.getDisplayName(), a.getRevision(), a.getUpdatedAt(), a.getUpdatedBy());
    }

    void validateFilter(Long categoryId, Boolean includeChildren) {
        if (categoryId == null && includeChildren != null)
            ArticleBodyCodec.invalidQuery("#/includeChildren", "categoryId is required with includeChildren");
        if (categoryId != null) ArticleWriter.require(categories.selectById(categoryId));
    }

    void size(int size) {
        if (size < 1 || size > 50) ArticleBodyCodec.invalidQuery("#/pageSize", "pageSize must be 1..50");
    }
}
