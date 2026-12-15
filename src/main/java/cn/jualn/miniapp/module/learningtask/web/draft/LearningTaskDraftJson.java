package cn.jualn.miniapp.module.learningtask.web.draft;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.web.audience.AudienceSelectionJson;
import cn.jualn.miniapp.module.learningtask.web.credit.CreditSelectionJson;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest.Create;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest.Edit;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest.Requirements;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.web.TaskRequestJson.*;

/**
 * Reject coercions, nulls, unknown properties and partial nested replacements before domain conversion.
 */
public final class LearningTaskDraftJson {
    private static final Set<String> FIELDS = Set.of("title", "description", "articleId", "requirements",
            "reviewRequired", "firstDeadline", "audience", "allowSupplement", "credit", "carriedAssignmentIds");

    private LearningTaskDraftJson() {
    }

    public static final class CreateDeserializer extends JsonDeserializer<Create> {
        @Override
        public Create deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode root = parser.getCodec().readTree(parser);
            object(root, "", Set.of("title", "description", "articleId", "requirements", "reviewRequired", "firstDeadline", "audience", "managementTarget", "allowSupplement", "credit", "replacesTaskId", "carriedAssignmentIds"));
            return new Create(text(root.get("title"), "title", 1, 120, true),
                    text(root.get("description"), "description", 0, 10000, false),
                    root.has("articleId") ? id(root.get("articleId"), "articleId") : null,
                    requirements(root.get("requirements")), bool(root.get("reviewRequired"), "reviewRequired"),
                    time(root.get("firstDeadline")), root.has("audience") ? AudienceSelectionJson.audience(root.get("audience")) : null, managementTarget(root.get("managementTarget")), optionalSupplement(root), root.has("credit") ? CreditSelectionJson.credit(root.get("credit")) : null,
                    root.has("replacesTaskId") ? id(root.get("replacesTaskId"), "replacesTaskId") : null, carried(root));
        }
    }

    public static final class EditDeserializer extends JsonDeserializer<Edit> {
        @Override
        public Edit deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode root = parser.getCodec().readTree(parser);
            object(root, "", FIELDS);
            if (root.isEmpty()) {
                throw invalid("patch");
            }
            return new Edit(root.has("title") ? text(root.get("title"), "title", 1, 120, true) : null,
                    root.has("description") ? text(root.get("description"), "description", 0, 10000, false) : null,
                    root.has("articleId"), root.has("articleId") && !root.get("articleId").isNull()
                    ? id(root.get("articleId"), "articleId") : null,
                    root.has("requirements") ? requirements(root.get("requirements")) : null,
                    root.has("reviewRequired") ? bool(root.get("reviewRequired"), "reviewRequired") : null,
                    root.has("firstDeadline") ? time(root.get("firstDeadline")) : null,
                    root.has("managementTarget") ? managementTarget(root.get("managementTarget")) : null,
                    root.has("audience") ? AudienceSelectionJson.audience(root.get("audience")) : null, optionalSupplement(root), root.has("credit"), root.hasNonNull("credit") ? CreditSelectionJson.credit(root.get("credit")) : null, carried(root));
        }
    }

    private static List<String> carried(JsonNode root) {
        return root.has("carriedAssignmentIds") ? strings(root.get("carriedAssignmentIds"), "carriedAssignmentIds", 1, 1000, 128) : null;
    }

    private static Boolean optionalSupplement(JsonNode root) {
        return root.has("allowSupplement") ? bool(root.get("allowSupplement"), "allowSupplement") : null;
    }

    private static UnifiedModels.Target managementTarget(JsonNode n) {
        if (n == null || !n.isObject()) throw invalid("managementTarget");
        String type = text(n.get("type"), "managementTarget/type", 1, 32, true);
        if ("PLATFORM".equals(type)) {
            object(n, "managementTarget", Set.of("type"));
            return new UnifiedModels.Target(type, null, null);
        }
        if (!"ORGANIZATION".equals(type)) throw invalid("managementTarget/type");
        object(n, "managementTarget", Set.of("type", "organizationId"));
        return new UnifiedModels.Target(type, null, id(n.get("organizationId"), "managementTarget/organizationId"));
    }

    private static Requirements requirements(JsonNode node) {
        String prefix = "requirements/";
        object(node, "requirements", Set.of("confirmationRequired", "minimumTextLength", "minimumFiles", "maximumFiles", "allowedFileKinds"));
        var kinds = strings(node.get("allowedFileKinds"), prefix + "allowedFileKinds", 0, 4, 16);
        if (!Set.of("IMAGE", "VIDEO", "PDF", "WORD").containsAll(kinds)) {
            throw invalid(prefix + "allowedFileKinds");
        }
        return new Requirements(bool(node.get("confirmationRequired"), prefix + "confirmationRequired"),
                integer(node.get("minimumTextLength"), prefix + "minimumTextLength", 0, 10000),
                integer(node.get("minimumFiles"), prefix + "minimumFiles", 0, 9),
                integer(node.get("maximumFiles"), prefix + "maximumFiles", 0, 9), kinds);
    }

}
