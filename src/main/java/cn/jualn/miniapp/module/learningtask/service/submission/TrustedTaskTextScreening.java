package cn.jualn.miniapp.module.learningtask.service.submission;

import cn.jualn.miniapp.module.learningtask.api.LearningTaskTextSafety;
import org.springframework.stereotype.Component;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

@Component
public class TrustedTaskTextScreening implements TaskTextScreening {
    private final LearningTaskTextSafety safety;

    public TrustedTaskTextScreening(LearningTaskTextSafety safety) {
        this.safety = safety;
    }

    @Override
    public void textSafety(long actor, String text) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            throw unavailable(Dependency.CONTENT_SAFETY);
        }
        safety.check(actor, text);
    }
}
