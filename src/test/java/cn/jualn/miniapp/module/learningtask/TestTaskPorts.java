package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.module.learningtask.service.access.CurrentTaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskResponsibilities;
import cn.jualn.miniapp.module.learningtask.service.assignment.TaskRecipients;
import cn.jualn.miniapp.module.learningtask.service.audience.TaskAudienceResolution;
import cn.jualn.miniapp.module.learningtask.service.credit.PlanTaskCredits;
import cn.jualn.miniapp.module.learningtask.service.credit.TaskCreditAccess;
import cn.jualn.miniapp.module.learningtask.service.draft.PublicTaskArticles;
import cn.jualn.miniapp.module.learningtask.service.draft.TaskArticles;
import cn.jualn.miniapp.module.learningtask.service.notification.DurableTaskNoticeAcceptance;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNoticeAcceptance;
import cn.jualn.miniapp.module.learningtask.service.submission.PrivateTaskMaterials;
import cn.jualn.miniapp.module.learningtask.service.submission.TaskMaterialAccess;
import cn.jualn.miniapp.module.learningtask.service.submission.TaskTextScreening;
import cn.jualn.miniapp.module.learningtask.service.submission.TrustedTaskTextScreening;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Map;
import org.springframework.beans.factory.BeanFactory;

/** Test fixture composition only. Production beans inject each capability independently. */
public interface TestTaskPorts extends TaskAuthority, TaskRecipients, TaskAudienceResolution, TaskArticles, TaskMaterialAccess, TaskTextScreening, TaskCreditAccess, TaskNoticeAcceptance {
    static TestTaskPorts integrated(BeanFactory context) {
        var collaborators = Map.<Class<?>, Class<?>>of(
                TaskAuthority.class, CurrentTaskAuthority.class,
                TaskRecipients.class, LearningTaskResponsibilities.class,
                TaskAudienceResolution.class, LearningTaskScopePolicy.class,
                TaskArticles.class, PublicTaskArticles.class,
                TaskMaterialAccess.class, PrivateTaskMaterials.class,
                TaskTextScreening.class, TrustedTaskTextScreening.class,
                TaskCreditAccess.class, PlanTaskCredits.class,
                TaskNoticeAcceptance.class, DurableTaskNoticeAcceptance.class);
        return (TestTaskPorts) Proxy.newProxyInstance(TestTaskPorts.class.getClassLoader(),
                new Class<?>[]{TestTaskPorts.class}, (proxy, method, args) -> {
                    try {
                        return method.invoke(context.getBean(collaborators.get(method.getDeclaringClass())), args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }
}
