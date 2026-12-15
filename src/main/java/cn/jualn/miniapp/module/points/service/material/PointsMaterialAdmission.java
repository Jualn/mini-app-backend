package cn.jualn.miniapp.module.points.service.material;

import cn.jualn.miniapp.module.points.model.application.ApplicationAction;

import cn.jualn.miniapp.module.points.service.application.PointsDependencies;

import cn.jualn.miniapp.module.media.service.PointMaterialAdmission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static cn.jualn.miniapp.module.points.model.PointsProblems.missing;
import static cn.jualn.miniapp.module.points.model.PointsProblems.forbidden;

@Service @RequiredArgsConstructor
@Transactional(propagation=Propagation.MANDATORY)
public class PointsMaterialAdmission implements PointMaterialAdmission {
    private final PointsDependencies dependencies;
    public void begin(long user) {
        dependencies.begin(ApplicationAction.CREATE,user);
        if(dependencies.actor(ApplicationAction.CREATE)!=user) throw missing();
        if(!dependencies.eligible(user)) throw forbidden("ineligible");
    }
    public void finish(long user) {dependencies.finishAdmission(user);}
}
