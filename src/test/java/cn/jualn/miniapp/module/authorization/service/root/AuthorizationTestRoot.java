package cn.jualn.miniapp.module.authorization.service.root;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import javax.sql.DataSource;
public final class AuthorizationTestRoot {
 public static void bootstrap(String url,DataSource source,long user) throws Exception {
  var tool=new RbacRootOperations(new RbacRootStore(url,source,new RbacCatalog()));
  tool.execute(tool.inspect(RbacRootOperations.Action.BOOTSTRAP,"isolated-test",null,user,"test-executor","test-approval","a".repeat(64)));
 }
 public static void initializeSubjects(org.springframework.jdbc.core.JdbcTemplate db) {
  db.update("INSERT INTO rbac_authorization_authority(user_id,version,updated_at) SELECT u.id,UUID(),UTC_TIMESTAMP(6) FROM user_profile u LEFT JOIN rbac_authorization_authority a ON a.user_id=u.id WHERE a.user_id IS NULL");
 }
 private AuthorizationTestRoot() {}
}
