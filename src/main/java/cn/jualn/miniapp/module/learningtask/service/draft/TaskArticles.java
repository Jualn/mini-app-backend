package cn.jualn.miniapp.module.learningtask.service.draft;

import java.util.Set;

/** LearningTask draft capability consumed by workflow owners. */
public interface TaskArticles {
    Set<Long> publiclyVisibleArticles(Set<Long> articleIds);

    void article(long actor, long articleId);
}
