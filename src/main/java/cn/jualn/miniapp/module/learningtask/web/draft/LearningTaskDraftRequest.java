package cn.jualn.miniapp.module.learningtask.web.draft;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.web.audience.AudienceSelectionRequest;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Closed canonical requests, independently strict from the legacy application's JSON defaults.
 */
public final class LearningTaskDraftRequest {
    private LearningTaskDraftRequest() {
    }

    public record Requirements(boolean confirmationRequired, int minimumTextLength, int minimumFiles,
                               int maximumFiles, List<String> allowedFileKinds) {
        public Requirements {
            allowedFileKinds = List.copyOf(allowedFileKinds);
        }
    }

    @JsonDeserialize(using = LearningTaskDraftJson.CreateDeserializer.class)
    public record Create(String title, String description, String articleId, Requirements requirements,
                         boolean reviewRequired, OffsetDateTime firstDeadline, AudienceSelectionRequest audience,
                         UnifiedModels.Target managementTarget, Boolean allowSupplement, CreditSelection credit,
                         String replacesTaskId, List<String> carriedAssignmentIds) {
    }

    @JsonDeserialize(using = LearningTaskDraftJson.EditDeserializer.class)
    public record Edit(String title, String description, boolean articlePresent, String articleId,
                       Requirements requirements, Boolean reviewRequired, OffsetDateTime firstDeadline,
                       UnifiedModels.Target managementTarget, AudienceSelectionRequest audience, Boolean allowSupplement, boolean creditPresent,
                       CreditSelection credit, List<String> carriedAssignmentIds) {
    }
}
