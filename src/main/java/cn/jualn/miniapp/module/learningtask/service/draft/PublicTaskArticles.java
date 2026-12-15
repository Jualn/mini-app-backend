package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.ArticleReferenceReadService;
import java.util.Set;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

@Component
public class PublicTaskArticles implements TaskArticles {
    private final ArticleReferenceReadService articles;

    public PublicTaskArticles(ArticleReferenceReadService articles) {
        this.articles = articles;
    }

    @Override
    public void article(long actor, long articleId) {
        try {
            articles.requirePublicReference(articleId);
        } catch (cn.jualn.miniapp.common.exception.ContractProblemException e) {
            if ("/problems/resource-unavailable".equals(e.getType())) throw conflict("resource-unavailable");
            if (e.getStatus().is5xxServerError()) throw articleUnavailable(e);
            throw e;
        }
    }

    @Override
    public Set<Long> publiclyVisibleArticles(Set<Long> ids) {
        try {
            return articles.publiclyVisibleIds(ids);
        } catch (DataAccessException e) {
            throw articleUnavailable(e);
        } catch (ContractProblemException e) {
            if (e.getStatus().is5xxServerError()) throw articleUnavailable(e);
            throw e;
        }
    }

    private cn.jualn.miniapp.common.exception.ContractProblemException articleUnavailable(RuntimeException cause) {
        var problem = unavailable(Dependency.AUTHORIZATION);
        problem.initCause(cause);
        return problem;
    }
}
