package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.module.points.model.application.ApplicationAction;

import cn.jualn.miniapp.module.points.service.material.PointsPrivateMaterials;

import cn.jualn.miniapp.module.media.bo.PointMaterialBO;
import cn.jualn.miniapp.module.points.mapper.PointsMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.points.model.PointsProblems.missing;

import static cn.jualn.miniapp.module.points.service.application.PointApplicationTransactions.outsideTransaction;

@Service
public class PointApplicationMaterials {
    private final PointsDependencies dependencies;
    private final PointsPrivateMaterials materials;
    private final PointApplicationRecords records;
    private final TransactionTemplate transaction;
    private final TransactionTemplate targetLookup;

    public PointApplicationMaterials(PointsMapper db, PointsDependencies dependencies, PointsPrivateMaterials materials,
                                     PlatformTransactionManager manager) {
        this.dependencies = dependencies;
        this.materials = materials;
        this.records = new PointApplicationRecords(db, dependencies);
        this.transaction = PointApplicationTransactions.repeatableRead(manager);
        this.targetLookup = PointApplicationTransactions.targetLookup(manager);
    }

    public PointMaterialBO.File myFile(String file) {
        outsideTransaction();
        long actor = dependencies.actor(ApplicationAction.MY_READ);
        return transaction.execute(status -> {
            dependencies.begin(ApplicationAction.MY_READ, actor);
            var value = materials.candidate(file);
            if (value.applicationId() == null) {
                var draft = materials.read(actor, file);
                dependencies.finish(ApplicationAction.MY_READ, actor, actor, false);
                return draft;
            }
            var application = records.application(records.requiredApplication(value.applicationId()));
            records.requireOwn(actor, application);
            if (!application.fileIds().contains(file)) throw missing();
            dependencies.finishApplication(ApplicationAction.MY_READ, actor, application, false);
            return value;
        });
    }

    public PointMaterialBO.Access myFileAccess(String file) {
        outsideTransaction();
        long actor = dependencies.actor(ApplicationAction.MY_READ);
        return transaction.execute(status -> {
            dependencies.begin(ApplicationAction.MY_READ, actor);
            var value = materials.candidate(file);
            if (value.applicationId() == null) {
                var access = materials.draftAccess(actor, file);
                dependencies.finish(ApplicationAction.MY_READ, actor, actor, false);
                return access;
            }
            var application = records.application(records.requiredApplication(value.applicationId()));
            records.requireOwn(actor, application);
            if (!application.fileIds().contains(file)) throw missing();
            var access = materials.reviewAccess(actor, file, application.applicationId(), application.applicantUserId());
            dependencies.finishApplication(ApplicationAction.MY_READ, actor, application, false);
            return access;
        });
    }

    /**
     * File association, authorization, signature and audit remain in the same owner transaction.
     */
    public PointMaterialBO.Access reviewFileAccess(long actor, String file, long applicationId, long owner) {
        outsideTransaction();
        if (dependencies.actor(ApplicationAction.MATERIAL_READ) != actor) throw missing();
        var target = targetLookup.execute(status -> records.requiredApplication(applicationId));
        return transaction.execute(status -> {
            dependencies.begin(ApplicationAction.MATERIAL_READ, actor, target.getApplicantUserId());
            dependencies.requireApplication(actor, records.application(target), ApplicationAction.MATERIAL_READ);
            var current = records.application(records.requiredApplication(applicationId));
            if (current.applicantUserId() != owner || !current.fileIds().contains(file)) throw missing();
            var access = materials.reviewAccess(actor, file, applicationId, owner);
            dependencies.finishApplication(ApplicationAction.MATERIAL_READ, actor, current, false);
            return access;
        });
    }

}
