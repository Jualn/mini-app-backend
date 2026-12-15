package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.authorization.service.access.BusinessAuthorizationLease;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;

import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.model.RbacModels;

import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.service.ArticleOrganizationPolicy;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
import cn.jualn.miniapp.module.media.controller.CanonicalAttachmentController;
import cn.jualn.miniapp.module.media.converter.AttachmentConverter;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.service.*;
import cn.jualn.miniapp.module.media.service.impl.AttachmentReadServiceImpl;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.security.AdminContextFixture;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real Spring propagation/commit callbacks; JDBC locks themselves are verified in MySQL suites. */
class AuthorizationTransactionProtocolTest {
    final PersonMapper persons=mock(PersonMapper.class);
    final RbacMapper rbac=mock(RbacMapper.class);
    final RbacAuthorizationReader reader=mock(RbacAuthorizationReader.class);
    TransactionalAuthorization authorization;
    DataSourceTransactionManager manager;
    TransactionTemplate transaction;
    Connection connection;

    @BeforeEach void setup() throws Exception {
        connection=mock(Connection.class);when(connection.getAutoCommit()).thenReturn(true);
        var source=mock(DataSource.class);when(source.getConnection()).thenReturn(connection);
        manager=new DataSourceTransactionManager(source);
        transaction=new TransactionTemplate(manager);
        transaction.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
        var proxy=new ProxyFactory(new TransactionalAuthorization(rbac,reader,new PersonAuthorityGate(persons)));
        proxy.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        authorization=(TransactionalAuthorization)proxy.getProxy();
        when(rbac.lockGovernance()).thenReturn("ROOT");
        when(rbac.lockSubject(anyLong())).thenAnswer(call->{
            var subject=new RbacModels.Subject();subject.setSource("ASSIGNMENT");subject.setVersion("version");return subject;
        });
    }

    @Test void entryRequiresCallerTransactionAndLocksGateBeforeOrderedSubjects() {
        assertThrows(IllegalTransactionStateException.class,()->authorization.begin(PersonAuthorityGate.Access.SHARED,9));
        verifyNoInteractions(persons,rbac);
        when(persons.gateExclusive()).thenReturn(7L);
        long epoch=transaction.execute(status->authorization.begin(PersonAuthorityGate.Access.EXCLUSIVE,9,2,9));
        assertEquals(7L,epoch);
        var order=inOrder(persons,rbac);
        order.verify(persons).gateExclusive();order.verify(rbac).lockGovernance();
        order.verify(rbac).lockSubject(2);order.verify(rbac).lockSubject(9);
        verify(rbac,times(2)).lockSubject(anyLong());
    }

    @Test void unavailableGovernanceNeverReadsOrLocksSubject() {
        when(rbac.lockGovernance()).thenReturn(null);
        assertThrows(RuntimeException.class,()->transaction.execute(status->authorization.begin(PersonAuthorityGate.Access.SHARED,9)));
        var order=inOrder(persons,rbac);order.verify(persons).gateShared();order.verify(rbac).lockGovernance();
        verify(rbac,never()).lockSubject(anyLong());verifyNoInteractions(reader);
    }

    @Test void finalAuthorizationFailureRollsBackTheOwningTransaction() throws Exception {
        var lease=new BusinessAuthorizationLease(authorization,reader);
        var checks=new AtomicInteger();
        assertThrows(IllegalStateException.class,()->transaction.executeWithoutResult(status->lease.require(9,decision->{
            if(checks.incrementAndGet()==2) throw new IllegalStateException("expired before commit");
        })));
        assertEquals(2,checks.get());verify(reader,times(2)).readCurrent(eq(9L),any());
        verify(connection).rollback();verify(connection,never()).commit();
    }

    @Test void articleCandidateReadUsesOrganizationScopeWithoutEnteringTheWriteLease() throws Exception {
        var decision=mock(RbacModels.Decision.class);
        when(decision.allows("media:read","ARTICLE")).thenReturn(true);
        when(decision.managementOwner("ARTICLE","article:read")).thenReturn("root");
        when(reader.read(9)).thenReturn(decision);
        when(reader.readCurrent(eq(9L),any())).thenReturn(decision);
        when(rbac.now()).thenReturn(LocalDateTime.of(2026,12,3,12,0));
        var current=new CurrentAuthorization(reader);
        ReflectionTestUtils.setField(current,"lease",new BusinessAuthorizationLease(authorization,reader));

        var scopes=mock(PersonBusinessScopes.class);
        when(scopes.allOrganizations()).thenReturn(List.of("org"));
        var organizations=new ArticleOrganizationPolicy(scopes,authorization,mock(UnifiedDutyReader.class),mock(ArticleMapper.class));
        var attachments=mock(MediaAttachmentMapper.class);
        when(attachments.readableArticleMedia(List.of(27L),9,true,List.of("org")))
                .thenReturn(List.of(27L),List.of());
        var media=mock(MediaQueries.class);
        when(media.getAttachment(27L)).thenReturn(MediaAttachmentBO.builder().id(27L).kind("IMAGE")
                .objectKey("article/retained/9/image").retention("CANDIDATE").expiresAt(LocalDateTime.of(2026,12,4,12,0))
                .registeredBy(9L).build());
        var articleMedia=mock(ArticleMediaService.class);
        doAnswer(call->{current.requireArticle(9,"media:read");return null;}).when(articleMedia).authorizeRead();
        var access=new MediaAccessService(current,attachments,media,mock(MediaUploadRecordService.class),articleMedia);
        ReflectionTestUtils.setField(access,"articleOrganizations",organizations);
        var proxy=new ProxyFactory(access);
        proxy.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        var mediaAccess=(MediaAccess)proxy.getProxy();
        var reads=new AttachmentReadServiceImpl(media,mediaAccess,null,null,null,null,null);
        var controller=new CanonicalAttachmentController(reads,mediaAccess,null,new AttachmentConverter(),null);
        var mvc=MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new cn.jualn.miniapp.common.exception.GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper().findAndRegisterModules()))
                .build();

        AdminContextFixture.open(9);
        try {
            mvc.perform(get("/v1/admin/attachments/27"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.retention").value("CANDIDATE"));
            mvc.perform(get("/v1/admin/attachments/27")).andExpect(status().isNotFound());
        } finally {
            AdminContextFixture.close();
        }
    }
}
