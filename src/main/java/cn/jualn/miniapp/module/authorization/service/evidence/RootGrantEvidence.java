package cn.jualn.miniapp.module.authorization.service.evidence;

import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Assignment;
import cn.jualn.miniapp.module.authorization.support.RbacProblems;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Validates the immutable ROOT grant witness. Historical source/role mappings never execute here. */
public final class RootGrantEvidence {
    public static void require(RbacMapper mapper, Assignment assignment) {
        var origin=mapper.initialControlGrantOrigin(assignment);
        if(origin==null || origin.ordinaryGrants()+origin.offlineGrants()!=1)throw RbacProblems.unavailable();
        if(origin.ordinaryGrants()==1)return;
        var proofs=mapper.offlineGrantProofs(List.of(assignment));
        if(proofs.size()!=1)throw RbacProblems.unavailable();
        var proof=proofs.get(0);
        if(!Objects.equals(proof.effectId(),assignment.getGrantChangeId()) || !Objects.equals(proof.assignmentId(),assignment.getId())
                || !Objects.equals(proof.userId(),assignment.getUserId()) || proof.occurredAt()==null || proof.kind()==null || proof.snapshotVersion()==null || !Set.of(1,2,3,4).contains(proof.snapshotVersion())
                || !Set.of("BOOTSTRAP","TRANSFER","RECOVERY","CORRECT_INITIAL_ROOT").contains(proof.kind()))throw RbacProblems.unavailable();
        try {
            var rows=RbacEvidenceCodec.mapper().readTree(proof.afterSnapshot()).path("assignments");
            int matches=0;
            for(var row:rows)if(assignment.getId().equals(row.path("id").asText())) {
                var original=RbacEvidenceCodec.mapper().treeToValue(row,Assignment.class);
                if(!Objects.equals(original.getUserId(),assignment.getUserId()) || !"ROOT".equals(original.getRoleCode())
                        || !"AUTHORIZATION".equals(original.getNamespace()) || !"GLOBAL".equals(original.getScopeType())
                        || !Objects.equals(original.getVersion(),assignment.getVersion())
                        || !Objects.equals(original.getGrantChangeId(),assignment.getGrantChangeId())
                        || !Objects.equals(original.getGrantedAt(),assignment.getGrantedAt()) || original.getExpiresAt()!=null
                        || original.getRevokedAt()!=null)throw RbacProblems.unavailable();
                matches++;
            }
            if(matches!=1)throw RbacProblems.unavailable();
        }catch(java.io.IOException failure){throw RbacProblems.unavailable();}
    }
    private RootGrantEvidence() {}
}
