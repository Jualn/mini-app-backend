package cn.jualn.miniapp.module.learningtask.service.submission;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public record SubmitMaterialCommand(String text, List<Long> fileIds, Boolean confirmed,
                       @JsonInclude(JsonInclude.Include.NON_NULL) String acknowledgedConfigurationVersion) {
    public SubmitMaterialCommand(String text, List<Long> fileIds, Boolean confirmed) {
        this(text, fileIds, confirmed, null);
    }

    public SubmitMaterialCommand {
        fileIds = fileIds == null ? List.of() : List.copyOf(fileIds);
    }
}
