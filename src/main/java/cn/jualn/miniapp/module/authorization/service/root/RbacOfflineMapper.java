package cn.jualn.miniapp.module.authorization.service.root;

import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.time.LocalDateTime;

/**
 * Deliberately no @Mapper: only the explicit offline context registers this writer.
 */
interface RbacOfflineMapper {
    String serverVersion();
    String serverUuid();
    String database();

    Long lockEpoch();
    int advanceEpoch(@Param("epoch") long epoch);
    List<RbacRootOperations.Impact> impacts(@Param("root") String root, @Param("now") LocalDateTime now);
    List<RbacRootOperations.Impact> independentAssignments();

    RbacHistoricalEvidence.StoredOperation operation(String id);

    List<RbacHistoricalEvidence.StoredEffect> effects(String id);

    long rootHistory();

    int insertOperation(RbacHistoricalEvidence.StoredOperation operation);

    int insertEffect(@Param("operation") String operation, @Param("effect") RbacHistoricalEvidence.Effect effect,
                     @Param("before") String before, @Param("after") String after);
}
