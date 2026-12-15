package cn.jualn.miniapp.module.article.service;

import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.article.bo.*;
import cn.jualn.miniapp.module.article.entity.*;
import cn.jualn.miniapp.module.article.mapper.*;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskArticleUsage;
import cn.jualn.miniapp.module.media.service.ArticleMediaService;
import cn.jualn.miniapp.module.media.service.MediaQueries;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ArticleManagement {
    private final ArticleMapper articles;
    private final LearningTaskArticleUsage taskUsage;
    private final ArticleCategoryMapper categories;
    private final ArticleWriter writer;
    private final ArticleOrganizationPolicy organizations;
    private final ArticleAuthorization authorization;
    private final ArticleBodyCodec codec;
    private final ArticleSafetyChecks safety;
    private final MediaQueries media;
    private final ArticleMediaService articleMedia;
    private final ObjectMapper json;
    private final ArticleProjection projection;

    public record Usage(boolean hasReferences, boolean canDelete, boolean hasActiveReferences, boolean canUnpublish) {}

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ArticleAdminPageBO listAdmin(int page, int pageSize, String status, Long categoryId, Long publisherId, String q, String sort) {
        return listAdmin(page, pageSize, status, categoryId, null, publisherId, null, q, sort);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ArticleAdminPageBO listAdmin(int page, int pageSize, String status, Long categoryId, Boolean includeChildren, Long publisherId, String q, String sort) {
        return listAdmin(page, pageSize, status, categoryId, includeChildren, publisherId, null, q, sort);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ArticleAdminPageBO listAdmin(int page, int pageSize, String status, Long categoryId, Boolean includeChildren, Long publisherId, String publisherOrgId, String q, String sort) {
        return listAdmin(page, pageSize, status, categoryId, includeChildren, publisherId, publisherOrgId, q, sort, false);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ArticleBO getAdmin(long id) {
        long actor = organizations.begin("article:read");
        var row = ArticleWriter.require(articles.selectById(id));
        // Preserve the existing exact ARTICLE/read controlled legacy policy, never as write scope.
        if (projection.effectiveOrganization(row) != null && !organizations.readable(actor).contains(row.getPublisherOrgId()))
            ArticleWriter.require(null);
        if (projection.effectiveOrganization(row) == null && row.getPublisherId() == null)
            throw ArticleOrganizationPolicy.unavailable();
        return projection.result(row, false, true);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ArticleAdminPageBO listAdmin(int page, int size, String status, Long categoryId, Boolean includeChildren, Long publisherId, String publisherOrgId, String q, String sort, boolean deleted) {
        long actor = organizations.begin("article:read");
        projection.size(size);
        if (publisherId != null && publisherOrgId != null)
            ArticleBodyCodec.invalidQuery("#/publisherOrgId", "Publisher ID namespaces cannot be combined");
        var allowed = organizations.readable(actor);
        if (publisherOrgId != null) {
            if (publisherOrgId.isEmpty() || ArticleBodyCodec.length(publisherOrgId) > 128)
                ArticleBodyCodec.invalidQuery("#/publisherOrgId", "Invalid organization ID");
            organizations.requireReadOrganization(actor, publisherOrgId);
        }
        if (page < 1 || !Set.of("-updatedAt", "-createdAt", "-publishedAt").contains(sort) || (status != null && !Set.of("DRAFT", "PUBLISHED", "UNPUBLISHED").contains(status)))
            ArticleBodyCodec.invalidQuery("#", "Invalid list query");
        if (q != null && (q.isBlank() || ArticleBodyCodec.length(q) > 120))
            ArticleBodyCodec.invalidQuery("#/q", "Invalid search text");
        projection.validateFilter(categoryId, includeChildren);
        var rows = articles.adminPage(status, categoryId, Boolean.TRUE.equals(includeChildren), publisherId, publisherOrgId, allowed, q, sort, (long) (page - 1) * size, size, deleted);
        return new ArticleAdminPageBO(rows.stream().map(a -> projection.result(a, false, false)).toList(), page, size, articles.adminCount(status, categoryId, Boolean.TRUE.equals(includeChildren), publisherId, publisherOrgId, allowed, q, deleted));
    }

    public ArticleBO create(ArticleSaveBO command) {
        organizationCapability(ArticleAuthorization.Capability.CREATE);
        validateSave(command);
        organizations.prepare("article:edit", null, command, false);
        return projection.result(writer.create(command), false, true);
    }

    public ArticleBO replace(long id, ArticleSaveBO command, String ifMatch) {
        long operator = organizationCapability(ArticleAuthorization.Capability.EDIT);
        Article current = ArticleWriter.require(articles.selectById(id));
        ArticleWriter.active(current);
        command = writer.preserve(command, current);
        validateSave(command);
        var proof = organizations.prepare("article:edit", id, command, "PUBLISHED".equals(current.getPublishStatus()));
        StrongEtag.requireStrict(ifMatch, "article", id, current.getRevision());
        if ("PUBLISHED".equals(current.getPublishStatus())) {
            organizationCapability(ArticleAuthorization.Capability.PUBLISH);
            checkPublication(id, command, operator, proof.freeze() ? proof.name() : null);
        }
        return projection.result(writer.replace(id, command, ifMatch, proof.freeze() ? proof.name() : null), false, true);
    }

    public ArticleBO publish(long id, String ifMatch) {
        long operator = organizationCapability(ArticleAuthorization.Capability.PUBLISH);
        Article current = ArticleWriter.require(articles.selectById(id));
        ArticleWriter.active(current);
        var proof = organizations.prepare("article:publish", id, null, true);
        StrongEtag.requireStrict(ifMatch, "article", id, current.getRevision());
        if ("PUBLISHED".equals(current.getPublishStatus()))
            throw ContractProblemException.conflict("lifecycle-conflict", "Article is already published");
        checkPublication(id, new ArticleSaveBO(current.getTitle(), current.getSummary(), current.getCategoryId(), current.getPublisherId(), current.getCoverAttachmentId(), projection.body(current), current.getCommentsEnabled(), current.getPublisherOrgId(), ArticleStoredFields.files(current, json), ArticleStoredFields.read(current.getSource(), json), true), operator, proof.name());
        return projection.result(writer.transition(id, ifMatch, true, proof.name()), false, true);
    }

    public ArticleBO unpublish(long id, String ifMatch) {
        return unpublish(id, ifMatch, "NORMAL", null);
    }

    public ArticleBO unpublish(long id, String ifMatch, String mode, String reason) {
        organizationCapability(ArticleAuthorization.Capability.UNPUBLISH);
        return projection.result(writer.unpublish(id, ifMatch, mode, reason), false, true);
    }

    public void delete(long id, String ifMatch) {
        writer.deletion(id, ifMatch, false);
    }

    public ArticleBO restore(long id, String ifMatch) {
        return projection.result(writer.deletion(id, ifMatch, true), false, true);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Usage learningTaskUsage(long id) {
        getAdmin(id);
        long actor = organizations.begin("article:read");
        var row = ArticleWriter.require(articles.selectById(id));
        boolean references = taskUsage.hasReferences(id);
        boolean eligible = false;
        if (row.getDeletedAt() == null && !"PUBLISHED".equals(row.getPublishStatus())) {
            try {
                writer.deletionProof(actor, row);
                eligible = true;
            } catch (ContractProblemException e) {
                if (e.getStatus().is5xxServerError()) throw e;
            }
        }
        boolean active = taskUsage.hasActiveReferences(id), canUnpublish = false;
        if (row.getDeletedAt() == null && "PUBLISHED".equals(row.getPublishStatus())) {
            try {
                organizations.check(actor, "article:unpublish", row, null, false);
                canUnpublish = !active;
            } catch (ContractProblemException e) {
                if (e.getStatus().is5xxServerError()) throw e;
            }
        }
        return new Usage(references, eligible && !references, active, canUnpublish);
    }

    private long organizationCapability(ArticleAuthorization.Capability capability) {
        try {
            return authorization.require(capability);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE)
                throw ArticleOrganizationPolicy.unavailable();
            throw failure;
        }
    }

    private void validateSave(ArticleSaveBO command) {
        if (command == null || command.title() == null || ArticleBodyCodec.length(command.title()) > 120 || command.summary() == null || ArticleBodyCodec.length(command.summary()) > 500 || (command.publisherId() == null) == (command.publisherOrgId() == null))
            ArticleBodyCodec.invalid("#", "Invalid Article content");
        if (command.attachmentIds() != null)
            ArticleContentFields.files(json.valueToTree(command.attachmentIds().stream().map(String::valueOf).toList()));
        ArticleContentFields.source(command.source());
        if (command.attachmentIds() != null && !command.attachmentIds().isEmpty() || !codec.validate(command.body(), command.coverAttachmentId()).references().isEmpty())
            organizationCapability(ArticleAuthorization.Capability.MEDIA);
    }

    private void checkPublication(long articleId, ArticleSaveBO command, long operator, String signature) {
        var document = codec.validate(command.body(), command.coverAttachmentId());
        if (!document.references().isEmpty()) organizationCapability(ArticleAuthorization.Capability.MEDIA_READ);
        var category = command.categoryId() == null ? null : categories.selectById(command.categoryId());
        List<ContractProblemException.Violation> errors = new ArrayList<>();
        if (ArticleBodyCodec.blank(command.title()))
            errors.add(new ContractProblemException.Violation("body", "#/title", "INVALID_VALUE", "Title must not be blank"));
        if (!document.hasContent())
            errors.add(new ContractProblemException.Violation("body", "#/body", "INVALID_VALUE", "Body must contain text or media"));
        var parent = category == null || category.getParentId() == null ? null : categories.selectById(category.getParentId());
        if (category == null || !Boolean.TRUE.equals(category.getEnabled()) || (category.getParentId() != null && (parent == null || !Boolean.TRUE.equals(parent.getEnabled()))))
            errors.add(new ContractProblemException.Violation("body", "#/categoryId", "INVALID_REFERENCE", "Use an enabled category"));
        if (!errors.isEmpty())
            throw ContractProblemException.conflict("publish-validation-failed", "Publication validation failed", errors);
        List<cn.jualn.miniapp.module.media.bo.MediaAttachmentBO> attachments;
        try {
            attachments = media.requireArticleAttachments(document.references());
        } catch (ContractProblemException e) {
            if ("/problems/validation-error".equals(e.getType()))
                throw ContractProblemException.conflict("publish-validation-failed", "Publication media validation failed", e.getErrors());
            throw e;
        }
        var fileAttachments = articleMedia.requireDocuments(command.attachmentIds() == null ? List.of() : command.attachmentIds());
        if (!fileAttachments.isEmpty()) organizationCapability(ArticleAuthorization.Capability.MEDIA_READ);
        String fileNames = fileAttachments.stream().map(a -> a.getOriginalName()).collect(java.util.stream.Collectors.joining("\n"));
        String sourceText = command.source() == null ? "" : command.source().toString();
        String mediaNames = attachments.stream().map(a -> a.getOriginalName()).filter(Objects::nonNull).collect(java.util.stream.Collectors.joining("\n"));
        safety.text(operator, command.title() + "\n" + command.summary() + "\n" + document.safetyText() + "\n" + fileNames + "\n" + sourceText + "\n" + mediaNames + (signature == null ? "" : "\n" + signature));
        safety.media(operator, articleId, attachments);
    }
}
