package cn.jualn.miniapp.module.points.service.material;

import cn.jualn.miniapp.module.points.model.application.ApplicationAction;

/** Points actor and eligibility checks within one material transaction, without file execution. */
public interface MaterialEligibility {
    void begin(ApplicationAction action, long actor, long... targets);

    long actor(ApplicationAction action);

    boolean eligible(long user);

    void finishAdmission(long user);
}
