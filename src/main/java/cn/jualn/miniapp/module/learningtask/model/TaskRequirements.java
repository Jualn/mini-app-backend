package cn.jualn.miniapp.module.learningtask.model;

import java.util.List;

public record TaskRequirements(boolean confirmationRequired, int minimumTextLength, int minimumFiles,
                           int maximumFiles, List<MaterialFileKind> allowedFileKinds) {
    public TaskRequirements {
        allowedFileKinds = allowedFileKinds == null ? List.of() : List.copyOf(allowedFileKinds);
    }

    public boolean confirmationOnly() {
        return minimumTextLength == 0 && minimumFiles == 0;
    }
}
