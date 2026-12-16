package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.person.model.PersonScopeGrant;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationService;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import org.springframework.context.ApplicationContext;
import java.time.*;
import java.util.*;
public final class AuthorizationTestDuty {
 public static UnifiedModels.Receipt grant(ApplicationContext context,long actor,PersonScopeGrant.ScopeChange command,String key) {
  String code=command.actionSet().domain()==PersonScopeGrant.Domain.IDENTITY?(command.actionSet().actions().contains(PersonScopeGrant.Action.MAINTAIN)?"PERSON_IDENTITY_MAINTAIN":"PERSON_IDENTITY_READ")
   :command.actionSet().actions().contains(PersonScopeGrant.Action.MAINTAIN)?"ORG_MEMBER_MAINTAIN":"PERSON_ORGANIZATION_READ";
  var source=context.getBean(RbacAuthorizationReader.class).read(actor).grants().stream().filter(g->"ROOT".equals(g.roleCode())).findFirst().orElseThrow().assignmentId();
  var t=command.target();var selection=new UnifiedModels.Selection(code,new UnifiedModels.Target(t.type(),t.personId(),t.organizationId()),RbacTime.wire(command.validUntil()==null?LocalDateTime.now(ZoneOffset.UTC).plusDays(1).withNano(0):command.validUntil()),null);
  var intent=new UnifiedModels.Intent("GRANT",command.granteeUserId(),List.of(selection),source,null,null,"explicit fixture duty");
  var writer=context.getBean(UnifiedAuthorizationService.class);var preview=writer.preview(actor,intent,key);
  return writer.commit(actor,new UnifiedModels.Commit(preview.previewId(),intent),key+"-commit");
 }
 public static UnifiedModels.Receipt revoke(ApplicationContext context,long actor,String grantee,String scope,String key) {
  var writer=context.getBean(UnifiedAuthorizationService.class);
  var intent=new UnifiedModels.Intent("REVOKE",grantee,List.of(),null,"SCOPE",scope,"withdraw fixture scope");
  var preview=writer.preview(actor,intent,key);
  return writer.commit(actor,new UnifiedModels.Commit(preview.previewId(),intent),key+"-commit");
 }
 private AuthorizationTestDuty() {}
}
