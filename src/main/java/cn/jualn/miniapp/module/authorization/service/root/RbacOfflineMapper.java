package cn.jualn.miniapp.module.authorization.service.root;



import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * Deliberately no @Mapper: only the explicit offline context registers this writer.
 */
interface RbacOfflineMapper {
    String serverVersion();



    RbacHistoricalEvidence.StoredOperation operation(String id);

    List<RbacHistoricalEvidence.StoredEffect> effects(String id);

    long rootHistory();



    int insertOperation(RbacHistoricalEvidence.StoredOperation operation);

    int insertEffect(@Param("operation") String operation, @Param("effect") RbacHistoricalEvidence.Effect effect,
                     @Param("before") String before, @Param("after") String after);
}
