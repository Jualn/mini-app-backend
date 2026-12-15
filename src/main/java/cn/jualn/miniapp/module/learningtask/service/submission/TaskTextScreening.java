package cn.jualn.miniapp.module.learningtask.service.submission;




/** LearningTask submission capability consumed by workflow owners. */
public interface TaskTextScreening {
    void textSafety(long actor, String text);
}
