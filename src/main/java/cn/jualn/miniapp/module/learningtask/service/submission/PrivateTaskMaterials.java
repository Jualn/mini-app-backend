package cn.jualn.miniapp.module.learningtask.service.submission;

import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import java.util.List;
import org.springframework.stereotype.Component;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

@Component
public class PrivateTaskMaterials implements TaskMaterialAccess {
    private final cn.jualn.miniapp.module.media.service.learning.LearningMaterialService materials;

    public PrivateTaskMaterials(cn.jualn.miniapp.module.media.service.learning.LearningMaterialService materials) {
        this.materials = materials;
    }

    @Override
    public void publicationCapabilities(TaskRequirements requirements) {
        if (requirements.maximumFiles() == 0) return;
        if (materials == null) throw unavailable(Dependency.PRIVATE_MEDIA);
        materials.configuredRequirements(requirements.maximumFiles(), requirements.allowedFileKinds().stream().map(Enum::name).toList());
        // Text submission uses the same out-of-transaction trusted safety provider as drafts.
    }

    @Override
    public void preparePublicationCapabilities(TaskRequirements requirements) {
        if (requirements.maximumFiles() == 0) return;
        var current = materials.capabilities();
        if (requirements.maximumFiles() > current.maximumFiles() || !current.availableKinds().containsAll(requirements.allowedFileKinds().stream().map(Enum::name).toList()))
            throw unavailable(Dependency.PRIVATE_MEDIA);
    }

    @Override
    public void bindPrivateFiles(long userId, long assignmentId, long submissionId, List<Long> files, TaskRequirements requirements) {
        if (materials == null) throw unavailable(Dependency.PRIVATE_MEDIA);
        materials.bind(userId, assignmentId, submissionId, files, requirements.allowedFileKinds().stream().map(Enum::name).toList());
    }
}
