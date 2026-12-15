package cn.jualn.miniapp.module.user.service.impl;
import cn.jualn.miniapp.common.pagination.AdminIdCursorCodec;
import cn.jualn.miniapp.module.user.mapper.*;
import cn.jualn.miniapp.module.user.bo.*;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.user.service.*;
import org.junit.jupiter.api.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class UserServiceImplAdminCursorTest {
 @BeforeEach void identity(){cn.dev33.satoken.context.mock.SaTokenContextMockUtil.setMockContext();cn.jualn.miniapp.common.security.AdminStpUtil.STP_LOGIC.switchTo(9L);}
 @AfterEach void cleanup(){cn.dev33.satoken.context.mock.SaTokenContextMockUtil.clearContext();}
 @Test void noneFilterIncludesOrdinaryAccountsAndExcludesOnlyEffectiveManagementWhilePreservingCursor() {
  var mapper=mock(UserProfileMapper.class);var reader=mock(RbacAuthorizationReader.class);
  var at=LocalDateTime.of(2026,11,30,0,0);
  var root=new RbacModels.Grant("root","ROOT","AUTHORIZATION","GLOBAL",List.of("authorization:root-manage"),null);
  when(reader.managementDirectory()).thenReturn(Map.of(201L,new RbacModels.Decision(201,RbacModels.Source.ASSIGNMENT,"v","c",at,true,List.of(root))));
  var service=new UserServiceImpl(mapper,mock(UserAccountService.class),mock(UserWechatIdentityService.class),mock(cn.jualn.miniapp.infrastructure.cache.RedisService.class),mock(cn.jualn.miniapp.module.user.converter.UserConverter.class),mock(cn.jualn.miniapp.module.media.service.MediaService.class),mock(cn.jualn.miniapp.module.audit.service.ProfileSafetyCheckService.class),mock(org.springframework.transaction.PlatformTransactionManager.class),mock(CurrentAuthorization.class),reader);
  var row=new AdminUserListRow();row.setId(101L);row.setStatus(1);
  when(mapper.selectAdminUserPage(null,null,null,List.of(201L),null,null,"latest-login",200L,21)).thenReturn(List.of(row));
  var result=service.pageAdminUsers(AdminUserQueryBO.builder().managementKind("NONE").sort("latest-login").cursor(AdminIdCursorCodec.encode("latest-login",200L)).pageSize(20).build());
  assertEquals(101L,AdminIdCursorCodec.decode(result.getNextCursor(),"latest-login"));
  assertFalse(result.getItems().get(0).getManagement().canUseAdmin());assertEquals(1L,result.getSummary().getAdministrators());
  verify(reader,times(1)).managementDirectory();
 }
}
