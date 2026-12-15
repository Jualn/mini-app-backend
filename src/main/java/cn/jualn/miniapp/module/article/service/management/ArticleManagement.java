package cn.jualn.miniapp.module.article.service.management;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.article.api.ArticleSafetyChecks;
import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.model.ArticleDetail;
import cn.jualn.miniapp.module.article.service.access.ArticleAuthorization;
import cn.jualn.miniapp.module.article.service.access.ArticleAvailability;
import cn.jualn.miniapp.module.article.service.access.ArticleOrganizationPolicy;
import cn.jualn.miniapp.module.article.service.content.ArticleBodyCodec;
import cn.jualn.miniapp.module.article.service.content.ArticleContentFields;
import cn.jualn.miniapp.module.article.service.content.ArticleStoredFields;
import cn.jualn.miniapp.module.article.service.read.ArticleProjection;
import cn.jualn.miniapp.module.media.service.article.ArticleMediaService;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ArticleManagement {
    private final ArticleMapper articles;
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

    public ArticleDetail create(SaveArticleCommand command) {
        organizationCapability(ArticleAuthorization.Capability.CREATE);
        validateSave(command);
        organizations.prepare("article:edit", null, command, false);
        return projection.managementDetail(writer.create(command));
    }

    public ArticleDetail replace(long id, SaveArticleCommand command, String ifMatch) {
        long operator = organizationCapability(ArticleAuthorization.Capability.EDIT);
        Article current = ArticleAvailability.require(articles.selectById(id));
        ArticleWriter.active(current);
        command = writer.preserve(command, current);
        validateSave(command);
        var proof = organizations.prepare("article:edit", id, command, "PUBLISHED".equals(current.getPublishStatus()));
        StrongEtag.requireStrict(ifMatch, "article", id, current.getRevision());
        if ("PUBLISHED".equals(current.getPublishStatus())) {
            organizationCapability(ArticleAuthorization.Capability.PUBLISH);
            checkPublication(id, command, operator, proof.freeze() ? proof.name() : null);
        }
        return projection.managementDetail(writer.replace(id, command, ifMatch, proof.freeze() ? proof.name() : null));
    }

    public ArticleDetail publish(long id, String ifMatch) {
        long operator = organizationCapability(ArticleAuthorization.Capability.PUBLISH);
        Article current = ArticleAvailability.require(articles.selectById(id));
        ArticleWriter.active(current);
        var proof = organizations.prepare("article:publish", id, null, true);
        StrongEtag.requireStrict(ifMatch, "article", id, current.getRevision());
        if ("PUBLISHED".equals(current.getPublishStatus()))
            throw ContractProblemException.conflict("lifecycle-conflict", "Article is already published");
        checkPublication(id, new SaveArticleCommand(current.getTitle(), current.getSummary(), current.getCategoryId(), current.getPublisherId(), current.getCoverAttachmentId(), projection.body(current), current.getCommentsEnabled(), current.getPublisherOrgId(), ArticleStoredFields.files(current, json), ArticleStoredFields.read(current.getSource(), json), true), operator, proof.name());
        return projection.managementDetail(writer.transition(id, ifMatch, true, proof.name()));
    }

    public ArticleDetail unpublish(long id, String ifMatch) {
        return unpublish(id, ifMatch, "NORMAL", null);
    }

    public ArticleDetail unpublish(long id, String ifMatch, String mode, String reason) {
        organizationCapability(ArticleAuthorization.Capability.UNPUBLISH);
        return projection.managementDetail(writer.unpublish(id, ifMatch, mode, reason));
    }

    public void delete(long id, String ifMatch) {
        writer.deletion(id, ifMatch, false);
    }

    public ArticleDetail restore(long id, String ifMatch) {
        return projection.managementDetail(writer.deletion(id, ifMatch, true));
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

    private void validateSave(SaveArticleCommand command) {
        if (command == null || command.title() == null || StrictJsonFields.length(command.title()) > 120 || command.summary() == null || StrictJsonFields.length(command.summary()) > 500 || (command.publisherId() == null) == (command.publisherOrgId() == null))
            StrictJsonFields.invalid("#", "Invalid Article content");
        if (command.attachmentIds() != null)
            ArticleContentFields.files(json.valueToTree(command.attachmentIds().stream().map(String::valueOf).toList()));
        ArticleContentFields.source(command.source());
        if (command.attachmentIds() != null && !command.attachmentIds().isEmpty() || !codec.validate(command.body(), command.coverAttachmentId()).references().isEmpty())
            organizationCapability(ArticleAuthorization.Capability.MEDIA);
    }

    private void checkPublication(long articleId, SaveArticleCommand command, long operator, String signature) {
        var document = codec.validate(command.body(), command.coverAttachmentId());
        if (!document.references().isEmpty()) organizationCapability(ArticleAuthorization.Capability.MEDIA_READ);
        var category = command.categoryId() == null ? null : categories.selectById(command.categoryId());
        List<ContractProblemException.Violation> errors = new ArrayList<>();
        if (StrictJsonFields.blank(command.title()))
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
