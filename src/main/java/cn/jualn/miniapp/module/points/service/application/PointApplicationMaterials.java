package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.module.points.model.application.ApplicationAction;

import cn.jualn.miniapp.module.points.service.material.PointsPrivateMaterials;

import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.points.mapper.PointsMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.points.model.PointsProblems.missing;

import static cn.jualn.miniapp.module.points.service.application.PointApplicationTransactions.outsideTransaction;

@Service
public class PointApplicationMaterials {
    private final PointApplicationAccess access;
    private final PointsPrivateMaterials materials;
    private final PointApplicationRecords records;
    private final TransactionTemplate transaction;
    private final TransactionTemplate targetLookup;

    public PointApplicationMaterials(PointsMapper db, PointApplicationAccess access, PointsPrivateMaterials materials,
                                     PlatformTransactionManager manager) {
        this.access = access;
        this.materials = materials;
        this.records = new PointApplicationRecords(db, access);
        this.transaction = PointApplicationTransactions.repeatableRead(manager);
        this.targetLookup = PointApplicationTransactions.targetLookup(manager);
    }

    public PointMaterial.File myFile(String file) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.MY_READ);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.MY_READ, actor);
            var value = materials.candidate(file);
            if (value.applicationId() == null) {
                var draft = materials.read(actor, file);
                access.finish(ApplicationAction.MY_READ, actor, actor, false);
                return draft;
            }
            var application = records.application(records.requiredApplication(value.applicationId()));
            records.requireOwn(actor, application);
            if (!application.fileIds().contains(file)) throw missing();
            access.finishApplication(ApplicationAction.MY_READ, actor, application, false);
            return value;
        });
    }

    public PointMaterial.Access myFileAccess(String file) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.MY_READ);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.MY_READ, actor);
            var value = materials.candidate(file);
            if (value.applicationId() == null) {
                var signed = materials.draftAccess(actor, file);
                access.finish(ApplicationAction.MY_READ, actor, actor, false);
                return signed;
            }
            var application = records.application(records.requiredApplication(value.applicationId()));
            records.requireOwn(actor, application);
            if (!application.fileIds().contains(file)) throw missing();
            var signed = materials.reviewAccess(actor, file, application.applicationId(), application.applicantUserId());
            access.finishApplication(ApplicationAction.MY_READ, actor, application, false);
            return signed;
        });
    }

    /**
     * File association, authorization, signature and audit remain in the same owner transaction.
     */
    public PointMaterial.Access reviewFileAccess(long actor, String file, long applicationId, long owner) {
        outsideTransaction();
        if (access.actor(ApplicationAction.MATERIAL_READ) != actor) throw missing();
        var target = targetLookup.execute(status -> records.requiredApplication(applicationId));
        return transaction.execute(status -> {
            access.begin(ApplicationAction.MATERIAL_READ, actor, target.getApplicantUserId());
            access.requireApplication(actor, records.application(target), ApplicationAction.MATERIAL_READ);
            var current = records.application(records.requiredApplication(applicationId));
            if (current.applicantUserId() != owner || !current.fileIds().contains(file)) throw missing();
            var signed = materials.reviewAccess(actor, file, applicationId, owner);
            access.finishApplication(ApplicationAction.MATERIAL_READ, actor, current, false);
            return signed;
        });
    }

}
