package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;

/** Synthetic integration release only; production RbacCatalog still has an empty support list. */
public final class RbacIntegrationCatalog {
    private RbacIntegrationCatalog() {}
    public static RbacCatalog forArticle() {
        return new RbacCatalog();
    }
    public static RbacCatalog create() {
        return new RbacCatalog();
    }
}
