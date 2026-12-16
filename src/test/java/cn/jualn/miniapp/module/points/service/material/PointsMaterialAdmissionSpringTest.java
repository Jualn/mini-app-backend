package cn.jualn.miniapp.module.points.service.material;

import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.admin.auth.service.AdminTokenService;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.media.api.PointMaterialAdmission;
import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.media.entity.PointMaterialRow;
import cn.jualn.miniapp.module.media.mapper.PointMaterialMapper;
import cn.jualn.miniapp.module.media.service.points.PointMaterialProvider;
import cn.jualn.miniapp.module.media.service.points.PointMaterialService;
import cn.jualn.miniapp.module.person.api.AccountBinding;
import cn.jualn.miniapp.module.person.api.PersonLifecycle;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.points.mapper.PointsMapper;
import cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy;
import cn.jualn.miniapp.module.points.service.application.PointApplicationAccess;
import cn.jualn.miniapp.module.points.service.application.PointsService;
import cn.jualn.miniapp.module.points.service.notification.PointsResultNotifications;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.UnsatisfiedDependencyException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real constructor graph, mandatory proxy and Spring transaction callbacks; no database or COS. */
class PointsMaterialAdmissionSpringTest {
    private static final long USER = 41L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 8, 0);
    private static final List<PointMaterial.Declaration> FILES =
            List.of(new PointMaterial.Declaration("proof.pdf", "PDF", "application/pdf", 128));
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final Connection first = mock(Connection.class);
    private final Connection second = mock(Connection.class);
    private final PersonReadContext before = mock(PersonReadContext.class);
    private final PersonReadContext after = mock(PersonReadContext.class);
    private final PointMaterialMapper files = collaborator(PointMaterialMapper.class);
    private final PointMaterialProvider storage = collaborator(PointMaterialProvider.class);
    private final PersonFactReaders facts = collaborator(PersonFactReaders.class);
    private final PointsAcceptancePolicy acceptance = collaborator(PointsAcceptancePolicy.class);

    @EnableTransactionManagement
    static class Transactions {}

    private <T> T collaborator(Class<T> type) {
        T value = mock(type);
        context.getBeanFactory().registerSingleton(type.getName(), value);
        return value;
    }

    @BeforeEach
    void configure() throws Exception {
        context.setAllowCircularReferences(false);
        context.register(Transactions.class, PointMaterialService.class);
        var source = mock(DataSource.class);
        when(source.getConnection()).thenReturn(first, second);
        when(first.getAutoCommit()).thenReturn(true);
        when(second.getAutoCommit()).thenReturn(true);
        context.registerBean(DataSourceTransactionManager.class, () -> new DataSourceTransactionManager(source));
        context.registerBean(Clock.class, () -> Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    @AfterEach
    void close() {
        context.close();
    }

    private PointMaterialService start() {
        context.register(PointsService.class, PointsPrivateMaterials.class,
                PointsMaterialAdmission.class, PointApplicationAccess.class);
        context.registerBean(ObjectMapper.class, () -> new ObjectMapper());
        collaborator(PointsMapper.class);
        collaborator(PointsResultNotifications.class);
        collaborator(AdminAuditJournal.class);
        collaborator(CurrentAuthorization.class);
        collaborator(RbacCatalog.class);
        collaborator(UserAccountService.class);
        collaborator(AdminTokenService.class);
        collaborator(TransactionalAuthorization.class);
        collaborator(UserCurrentLoginAccess.class);
        var people = collaborator(PersonBusinessScopes.class);
        var policy = collaborator(PersonCatalog.class);
        context.refresh();
        when(people.currentAccountBinding(USER)).thenReturn(new AccountBinding("person", "binding"));
        when(people.lifecycle("person")).thenReturn(new PersonLifecycle("ACTIVE"));
        when(policy.pointsPolicyReady()).thenReturn(true);
        when(policy.pointsEligibleStage("eligible")).thenReturn(true);
        when(facts.open(USER)).thenReturn(before, after);
        for (var snapshot : List.of(before, after)) {
            var identity = identity(snapshot, null);
            when(snapshot.evaluatedAt()).thenReturn(NOW);
            when(snapshot.finalEvaluatedAt()).thenReturn(NOW);
            when(facts.beginFinalCheck(snapshot)).thenReturn(NOW);
            when(facts.identity("person", snapshot)).thenReturn(identity);
            when(facts.identityFinal("person", snapshot)).thenReturn(identity);
            when(acceptance.hasAcceptingOrganization(USER, snapshot, false)).thenReturn(true);
            when(acceptance.hasAcceptingOrganization(USER, snapshot, true)).thenReturn(true);
        }
        return context.getBean(PointMaterialService.class);
    }

    private static PersonFactReaders.IdentityFact identity(PersonReadContext snapshot, LocalDateTime until) {
        return new PersonFactReaders.IdentityFact(snapshot, PersonFactReaders.Outcome.KNOWN,
                null, "RECORDED", "eligible", "ACTIVE", NOW.minusDays(1), until, "1", "LOCAL_MANUAL");
    }

    @Test
    void missingAdmissionOwnerCannotStartMedia() {
        var failure = assertThrows(UnsatisfiedDependencyException.class, context::refresh);
        var missing = assertInstanceOf(NoSuchBeanDefinitionException.class, failure.getMostSpecificCause());
        assertEquals(PointMaterialAdmission.class, missing.getBeanType());
    }

    @Test
    void admissionIsMandatoryAndDoesNotOpenAnIndependentTransaction() {
        start();
        assertSame(context.getBean(PointApplicationAccess.class), context.getBean(MaterialEligibility.class));
        var admission = context.getBean(PointMaterialAdmission.class);
        assertThrows(IllegalTransactionStateException.class, () -> admission.begin(USER));
        assertThrows(IllegalTransactionStateException.class, () -> admission.finish(USER));
    }

    @Test
    void identityExpiryAtCommitRollsBackAllocationBeforeIssuingCredentials() throws Exception {
        var media = start();
        when(facts.identityFinal("person", before)).thenReturn(identity(before, null), identity(before, NOW));
        ineligible(() -> media.uploadForBinding(USER, FILES, "upload", "binding"));
        verify(files).insertFile(any());
        verify(first).rollback();
        verify(storage, never()).credentials(anyString(), anyList(), any());
    }

    @Test
    void acceptanceLostAtFinalizationRollsBackTheSecondTransaction() throws Exception {
        var media = start();
        when(storage.credentials(anyString(), anyList(), any())).thenAnswer(call -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            LocalDateTime expiry = call.getArgument(2);
            return new PointMaterial.Credentials("private", "region", call.getArgument(1),
                    "id", "secret", "token", expiry.toEpochSecond(ZoneOffset.UTC), null, call.getArgument(0), expiry);
        });
        when(acceptance.hasAcceptingOrganization(USER, after, true)).thenReturn(false);
        ineligible(() -> media.uploadForBinding(USER, FILES, "upload", "binding"));
        verify(first).commit();
        verify(files).fileExpiry(anyString(), any());
        verify(second).rollback();
    }

    @Test
    void registerMustReadmitAfterInspectionBeforeConfirmingTheFile() throws Exception {
        var media = start();
        var row = new PointMaterialRow();
        row.setOwnerUserId(USER);
        row.setProposalBindingId("binding");
        row.setFileId("file");
        row.setState("UPLOADING");
        row.setUploadExpiresAt(NOW.plusMinutes(10));
        row.setCleanupAfter(NOW.plusDays(1));
        row.setSourceKey("source");
        row.setRetainedKey("retained");
        row.setFileName("proof.pdf");
        row.setKind("PDF");
        row.setContentType("application/pdf");
        row.setSizeBytes(128);
        when(files.index("upload", 0)).thenReturn(row);
        doAnswer(call -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            when(acceptance.hasAcceptingOrganization(USER, after, false)).thenReturn(false);
            return null;
        }).when(storage).retainAndInspect("source", "retained", USER, FILES.get(0));
        ineligible(() -> media.registerForBinding(USER, "upload", 0, "register", "binding"));
        verify(first).commit();
        verify(storage).retainAndInspect("source", "retained", USER, FILES.get(0));
        verify(second).rollback();
        verify(files, never()).file(anyString());
        verify(files, never()).registered(anyString(), any());
    }

    private void ineligible(Executable operation) {
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(USER);
            var failure = assertThrows(ContractProblemException.class, operation);
            assertEquals("/problems/points-ineligible", failure.getType());
        }
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
    }
}
