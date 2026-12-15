package cn.jualn.miniapp.module.article.service.access;

import cn.jualn.miniapp.common.exception.ContractProblemException;

/** Missing and unavailable articles deliberately have the same external failure. */
public final class ArticleAvailability {
    private ArticleAvailability() {}

    public static <T> T require(T value) {
        if (value == null)
            throw ContractProblemException.notFound("Resource is unavailable");
        return value;
    }

}
