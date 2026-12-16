package cn.jualn.miniapp.module.points.service.material;

import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.media.service.points.PointMaterialService;
import cn.jualn.miniapp.module.points.service.hours.ServiceHoursProposals;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.denied;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;

/**
 * The two eligibility reads use separate proposal transactions. Do not hold one across
 * the media owner's external I/O or substitute this comparison for its in-transaction checks.
 */
@Service
@RequiredArgsConstructor
public class PointsMaterialIntake {
    private final ServiceHoursProposals proposals;
    private final PointMaterialService materials;

    public PointMaterial.Credentials upload(long actor, List<PointMaterial.Declaration> files, String key) {
        String binding = proposals.materialBinding(actor, true);
        if (files == null || files.stream().anyMatch(java.util.Objects::isNull)) throw invalid("files");
        var result = materials.uploadForBinding(actor, files, key, binding);
        verifyBinding(actor, binding);
        return result;
    }

    public PointMaterial.File register(long actor, String uploadId, int fileIndex, String key) {
        String binding = proposals.materialBinding(actor, true);
        var result = materials.registerForBinding(actor, uploadId, fileIndex, key, binding);
        verifyBinding(actor, binding);
        return result;
    }

    private void verifyBinding(long actor, String expected) {
        if (!expected.equals(proposals.materialBinding(actor, true))) throw denied();
    }
}
