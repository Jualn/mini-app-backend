package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RbacRoleNamespaceTest {
 @Test void formalNamespacesCannotAcquireGenericContentOrSafetyPermissions() {
  var catalog=new RbacCatalog();
  assertFalse(catalog.rolePermissions("CONTENT_REVIEWER","ARTICLE").contains("review:decide"));
  assertFalse(catalog.rolePermissions("EVENT_OPERATOR","ARTICLE").contains("media:write"));
  assertTrue(catalog.rolePermissions("CONTENT_EDITOR","ARTICLE").contains("article:edit"));
 }
}
