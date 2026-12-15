package cn.jualn.miniapp.module.learningtask.service.submission;

import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import java.util.List;

/** LearningTask submission capability consumed by workflow owners. */
public interface TaskMaterialAccess {
    /**
     * Publication must not create assignments that require unavailable material capabilities.
     * Includes full private upload/register/read/safety/retention when maximumFiles > 0.
     */
    void publicationCapabilities(TaskRequirements requirements);

    default void preparePublicationCapabilities(TaskRequirements requirements) {
        publicationCapabilities(requirements);
    }

    /**
     * Validate private immutable objects and bind ALL historical references in the same local transaction.
     */
    void bindPrivateFiles(long userId, long assignmentId, long submissionId, List<Long> files, TaskRequirements requirements);
}
