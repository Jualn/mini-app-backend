package cn.jualn.miniapp.module.officialcontent.web.management;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentCategory;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentStatus;
import cn.jualn.miniapp.module.officialcontent.service.management.SaveOfficialContentCommand;
import jakarta.validation.constraints.*;
import java.util.List;

public record OfficialContentSaveRequest(
        @NotBlank @Size(max = 120) String title,
        @NotNull @Size(max = 500) String summary,
        @NotBlank @Size(max = 50000) String body,
        @NotBlank @Size(max = 120) String publisher,
        @NotNull OfficialContentCategory category,
        @NotNull OfficialContentStatus publishStatus,
        @NotNull @Size(max = 20) List<@NotBlank @Pattern(regexp = "[1-9][0-9]{0,18}") String> imageAttachmentIds,
        @Pattern(regexp = "[1-9][0-9]{0,18}") String videoAttachmentId) {
    SaveOfficialContentCommand toCommand() {
        try {
            return new SaveOfficialContentCommand(title(), summary(), body(), publisher(),
                    category(), publishStatus(), imageAttachmentIds().stream().map(Long::valueOf).toList(),
                    videoAttachmentId() == null ? null : Long.valueOf(videoAttachmentId()));
        } catch (NumberFormatException ex) {
            throw ContractProblemException.validation(new ContractProblemException.Violation("body", "#/imageAttachmentIds", "INVALID_REFERENCE", "Invalid attachment ID"));
        }
    }
}
