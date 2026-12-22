package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.points.entity.PointApplication;
import cn.jualn.miniapp.module.points.entity.PointLedger;
import cn.jualn.miniapp.module.points.mapper.PointsMapper;
import cn.jualn.miniapp.module.points.mapper.PointsR3Mapper;
import cn.jualn.miniapp.module.points.model.application.PointsApplicationQuery;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class PointApplicationPageQueriesTest {
    private final PointsMapper db = mock(PointsMapper.class);
    private final PointsR3Mapper mapper = mock(PointsR3Mapper.class);
    private final PointApplicationAccess access = mock(PointApplicationAccess.class);
    private final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    private final PointApplicationQueries queries = new PointApplicationQueries(db, mapper, access, Clock.systemUTC(), tx);
    private final PointsApplicationQuery page = new PointsApplicationQuery(1, 20, null, null);

    @Test
    void emptyManagementLedgerPageDoesNotReadApplications() {
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(mapper.managementLedgers(null, page)).thenReturn(List.of());

        queries.managementLedgers(page, null, null);

        verifyNoInteractions(db);
    }

    @Test
    void readsDistinctApplicationIdsInOneBatchWithoutBypassingIntegrityCheck() {
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var a = new PointApplication();
        a.setId(12L);
        a.setPersonId("authorized-person");
        var first = ledger(12L);
        when(mapper.managementLedgers(null, page)).thenReturn(List.of(first, ledger(12L), ledger(13L)));
        when(db.applicationsByIds(List.of(12L, 13L))).thenReturn(List.of(a));

        assertThrows(ContractProblemException.class, () -> queries.managementLedgers(page, null, null));

        verify(db).applicationsByIds(List.of(12L, 13L));
        verifyNoMoreInteractions(db);
    }

    private static PointLedger ledger(long applicationId) {
        var row = new PointLedger();
        row.setApplicationId(applicationId);
        row.setPersonId("mismatched-person");
        return row;
    }
}
