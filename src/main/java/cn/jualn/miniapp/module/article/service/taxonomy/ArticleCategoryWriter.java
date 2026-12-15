package cn.jualn.miniapp.module.article.service.taxonomy;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.article.entity.ArticleCategory;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.model.ArticleTimestamp;
import cn.jualn.miniapp.module.article.service.access.ArticleAuthorization;
import cn.jualn.miniapp.module.article.service.access.ArticleAvailability;
import cn.jualn.miniapp.module.article.service.content.ArticleStoredFields;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ArticleCategoryWriter {
    private final ArticleMapper articles;
    private final ArticleCategoryMapper categories;
    private final ArticleAuthorization authorization;
    private final ObjectMapper json;
    private final AdminAuditJournal managementAudit;

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ArticleCategory saveCategory(Long id, SaveCategoryCommand command, String ifMatch) {
        long operator = authorization.require(ArticleAuthorization.Capability.CATEGORY_MANAGE);
        ArticleAvailability.require(articles.lockGuard());
        ArticleCategory value = id == null ? new ArticleCategory() : ArticleAvailability.require(categories.lock(id));
        if (id != null) StrongEtag.requireStrict(ifMatch, "article-category", id, value.getRevision());
        if (command.parentId() != null) {
            if (id != null && !Objects.equals(command.parentId(), value.getParentId()))
                StrictJsonFields.invalid("#/parentId", "Parent relationship is immutable");
            ArticleCategory parent = categories.lock(command.parentId());
            if (parent == null || parent.getParentId() != null || Objects.equals(id, command.parentId()))
                StrictJsonFields.invalid("#/parentId", "Parent must be an existing top-level category");
            if (id == null) value.setParentId(parent.getId());
        }
        if (id == null && categories.selectCount(new LambdaQueryWrapper<>()) >= 100)
            throw ContractProblemException.conflict("category-limit-reached", "At most 100 categories are allowed");
        if (command.sceneCodes() != null) {
            var currentScenes = ArticleStoredFields.scenes(value.getSceneCodes(), json);
            if (!currentScenes.equals(command.sceneCodes())) {
                StrictJsonFields.invalid("#/sceneCodes", "Scene bindings are fixed by the category initialization");
            }
        }
        value.setName(StrictJsonFields.trim(command.name()));
        value.setDisplayOrder(command.displayOrder());
        value.setEnabled(command.enabled());
        value.setUpdatedAt(ArticleTimestamp.now());
        value.setUpdatedBy(operator);
        if (id == null) {
            value.setCreatedAt(value.getUpdatedAt());
            value.setRevision(1L);
            value.setCreatedBy(operator);
        } else value.setRevision(value.getRevision() + 1);
        try {
            if ((id == null ? categories.insert(value) : categories.updateById(value)) != 1)
                throw new IllegalStateException("Category write failed");
        } catch (DuplicateKeyException e) {
            throw ContractProblemException.conflict("category-name-conflict", "Category name already exists");
        }
        managementAudit.operation(java.util.UUID.randomUUID().toString(), operator, id == null ? "createArticleCategory" : "replaceArticleCategory", "ARTICLE_CATEGORY", String.valueOf(value.getId()), java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
        return value;
    }

}
