package cn.jualn.miniapp.module.points.service.material;

import cn.jualn.miniapp.module.media.api.PointMaterialAdmission;
import cn.jualn.miniapp.module.points.model.application.ApplicationAction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.points.model.PointsProblems.forbidden;
import static cn.jualn.miniapp.module.points.model.PointsProblems.missing;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PointsMaterialAdmission implements PointMaterialAdmission {
    private final MaterialEligibility eligibility;

    @Override
    public void begin(long user) {
        eligibility.begin(ApplicationAction.CREATE, user);
        if (eligibility.actor(ApplicationAction.CREATE) != user) throw missing();
        if (!eligibility.eligible(user)) throw forbidden("ineligible");
    }

    @Override
    public void finish(long user) {
        eligibility.finishAdmission(user);
    }
}
