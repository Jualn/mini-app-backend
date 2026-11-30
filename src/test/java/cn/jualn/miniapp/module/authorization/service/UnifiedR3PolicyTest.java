package cn.jualn.miniapp.module.authorization.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class UnifiedR3PolicyTest {
 @Test void allFormalDutiesHaveExactDefinitionsAndRealTargetRestrictions() {
  var catalog=new RbacCatalog();var duties=new UnifiedDutyCatalog(catalog);
  assertEquals(81,duties.templates().size());
  for(var duty:duties.templates())assertEquals(catalog.rolePermissions(duty.roleCode(),duty.namespace()).stream().sorted().toList(),duty.permissions());
  assertEquals(java.util.Set.of("ORGANIZATION"),duties.template("ARTICLE_EDIT").targetTypes());
 }
}
