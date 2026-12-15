package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class UnifiedR3PolicyTest {
 @Test void allFormalDutiesHaveExactDefinitionsAndRealTargetRestrictions() {
  var catalog=new RbacCatalog();var duties=new UnifiedDutyCatalog(catalog);
  assertEquals(86,duties.templates().size());
  for(var duty:duties.templates())assertEquals(catalog.rolePermissions(duty.roleCode(),duty.namespace()).stream().sorted().toList(),duty.permissions());
  assertEquals(java.util.Set.of("ORGANIZATION"),duties.template("ARTICLE_EDIT").targetTypes());
  assertEquals(java.util.Set.of("ORGANIZATION", "PLATFORM"), duties.template("SERVICE_HOURS_RECOGNIZE").targetTypes());
  assertEquals(java.util.Set.of("PLATFORM"), duties.template("POINTS_PERSON_HISTORY_REPORT").targetTypes());
  assertNull(catalog.role("POINTS_REVIEWER"));
 }
}
