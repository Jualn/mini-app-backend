package cn.jualn.miniapp.module.learningtask.web.draft;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.model.CreditPeriod;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest.Audience;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest.Create;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest.Edit;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest.Filter;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest.Requirements;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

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
                    time(root.get("firstDeadline")), root.has("audience") ? audience(root.get("audience")) : null, managementTarget(root.get("managementTarget")), optionalSupplement(root), root.has("credit") ? credit(root.get("credit")) : null,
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
                    root.has("audience") ? audience(root.get("audience")) : null, optionalSupplement(root), root.has("credit"), root.hasNonNull("credit") ? credit(root.get("credit")) : null, carried(root));
        }
    }

    private static List<String> carried(JsonNode root) {
        return root.has("carriedAssignmentIds") ? strings(root.get("carriedAssignmentIds"), "carriedAssignmentIds", 1, 1000, 128) : null;
    }

    public static CreditSelection credit(JsonNode node) {
        object(node, "credit", Set.of("planId", "revisionId", "period", "project", "creditedOn"));
        var period = node.path("period");
        object(period, "credit/period", Set.of("from", "through"));
        try {
            var from = java.time.LocalDate.parse(text(period.get("from"), "credit/period/from", 10, 10, true));
            var through = java.time.LocalDate.parse(text(period.get("through"), "credit/period/through", 10, 10, true));
            if (from.getYear() < 1000 || through.getYear() > 9999 || through.isBefore(from)) throw invalid("credit/period");
            var day = node.has("creditedOn") ? java.time.LocalDate.parse(text(node.get("creditedOn"),"credit/creditedOn",10,10,true)) : null;
            if (day != null ? day.isBefore(from) || day.isAfter(through)
                    : from.getYear()!=through.getYear() || (from.getMonthValue()-1)/3!=(through.getMonthValue()-1)/3)
                throw invalid("credit/creditedOn");
            var project = node.has("project") ? id(node.get("project"),"credit/project") : null;
            if (project != null && !"LEARNING_TASK".equals(project) && !project.matches("CUSTOM_[A-Z0-9_]{1,48}"))
                throw invalid("credit/project");
            return new CreditSelection(
                    id(node.get("planId"), "credit/planId"), id(node.get("revisionId"), "credit/revisionId"),
                    new CreditPeriod(from, through), project, day);
        } catch (DateTimeParseException failure) {
            throw invalid("credit/period");
        }
    }

    private static List<Integer> years(JsonNode filter, String key) {
        if (!filter.has(key)) return List.of();
        var values = filter.path(key);
        var years = new java.util.LinkedHashSet<Integer>();
        if (!values.isArray() || values.isEmpty()) throw invalid(key);
        for (var year : values)
            if (!year.isIntegralNumber() || !year.canConvertToInt() || year.intValue()<1000 || year.intValue()>9999
                    || !years.add(year.intValue())) throw invalid(key);
        return List.copyOf(years);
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

    public static Audience audience(JsonNode node) {
        object(node, "audience", Set.of("persons", "accounts"));
        if (!node.has("persons") && !node.has("accounts")) throw invalid("audience");
        LearningTaskDraftRequest.Persons persons = null;
        LearningTaskDraftRequest.Accounts accounts = null;
        if (node.has("persons")) {
            var p = node.get("persons");
            object(p, "audience/persons", Set.of("personIds", "filters", "authorizedScopeId", "organizationSelections"));
            var ids = p.has("personIds") ? strings(p.get("personIds"), "audience/persons/personIds", 1, 1000, 128) : List.<String>of();
            var filters = new ArrayList<Filter>();
            if (p.has("filters")) {
                var values = p.get("filters");
                if (!values.isArray() || values.isEmpty() || values.size() > 20)
                    throw invalid("audience/persons/filters");
                for (var filter : values) {
                    object(filter, "audience/persons/filters", Set.of("organizationIds", "identityIds", "developmentStageIds",
                            "cohortIds", "admissionYears", "excludedAdmissionYears"));
                    if (filter.isEmpty() || filter.size()==1 && filter.has("excludedAdmissionYears")) throw invalid("audience/persons/filters");
                    filters.add(new Filter(dimension(filter, "organizationIds"), dimension(filter, "identityIds"), dimension(filter, "developmentStageIds"),
                            dimension(filter,"cohortIds"), years(filter,"admissionYears"), years(filter,"excludedAdmissionYears")));
                }
            }
            String scope = p.has("authorizedScopeId") ? id(p.get("authorizedScopeId"), "audience/persons/authorizedScopeId") : null;
            if (ids.isEmpty() && filters.isEmpty() && scope == null) throw invalid("audience/persons");
            var groups = new ArrayList<LearningTaskDraftRequest.OrganizationSelection>();
            if (p.has("organizationSelections")) {
                var values = p.get("organizationSelections");
                if (!values.isArray() || values.isEmpty() || values.size() > 100) throw invalid("audience/persons/organizationSelections");
                var organizations = new HashSet<String>();
                for (var group : values) {
                    object(group, "audience/persons/organizationSelections", Set.of("organizationId", "personIds"));
                    String organization = id(group.get("organizationId"), "audience/persons/organizationSelections/organizationId");
                    var members = strings(group.get("personIds"), "audience/persons/organizationSelections/personIds", 1, 1000, 128);
                    if (!organizations.add(organization) || !ids.containsAll(members)) throw invalid("audience/persons/organizationSelections");
                    groups.add(new LearningTaskDraftRequest.OrganizationSelection(organization, members));
                }
            }
            persons = new LearningTaskDraftRequest.Persons(ids, List.copyOf(filters), scope, List.copyOf(groups));
        }
        if (node.hasNonNull("accounts")) {
            var a = node.get("accounts");
            object(a, "audience/accounts", Set.of("userIds"));
            accounts = new LearningTaskDraftRequest.Accounts(strings(a.get("userIds"), "audience/accounts/userIds", 1, 1000, 128));
        }
        return new Audience(persons, accounts);
    }

    private static List<String> dimension(JsonNode filter, String name) {
        return filter.has(name) ? strings(filter.get(name), "audience/filters/" + name, 1, 1000, 128) : List.of();
    }

    private static List<String> strings(JsonNode node, String field, int minimum, int maximum, int maxLength) {
        if (node == null || !node.isArray() || node.size() < minimum || node.size() > maximum) {
            throw invalid(field);
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            values.add(text(item, field, 1, maxLength, false));
        }
        if (new HashSet<>(values).size() != values.size()) {
            throw invalid(field);
        }
        return List.copyOf(values);
    }

    private static void object(JsonNode node, String field, Set<String> fields) {
        if (node == null || !node.isObject()) {
            throw invalid(field);
        }
        for (var names = node.fieldNames(); names.hasNext(); ) {
            String name = names.next();
            if (!fields.contains(name)) {
                throw invalid(field.isEmpty() ? name : field + "/" + name);
            }
        }
    }

    private static String id(JsonNode node, String field) {
        return text(node, field, 1, 128, false);
    }

    private static String text(JsonNode node, String field, int minimum, int maximum, boolean nonBlank) {
        if (node == null || !node.isTextual()) {
            throw invalid(field);
        }
        String value = node.textValue();
        int size = value.codePointCount(0, value.length());
        if (size < minimum || size > maximum || (nonBlank && value.codePoints().allMatch(
                point -> Character.isWhitespace(point) || Character.isSpaceChar(point) || point == 0xFEFF))) {
            throw invalid(field);
        }
        return value;
    }

    private static boolean bool(JsonNode node, String field) {
        if (node == null || !node.isBoolean()) {
            throw invalid(field);
        }
        return node.booleanValue();
    }

    private static int integer(JsonNode node, String field, int minimum, int maximum) {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToInt() ||
                node.intValue() < minimum || node.intValue() > maximum) {
            throw invalid(field);
        }
        return node.intValue();
    }

    public static OffsetDateTime time(JsonNode node) {
        String value = text(node, "firstDeadline", 1, 128, false);
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}[Tt]\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?(?:[Zz]|[+-]\\d{2}:\\d{2})")) {
            throw invalid("firstDeadline");
        }
        try {
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException invalidTime) {
            throw invalid("firstDeadline");
        }
    }

    public static java.time.OffsetDateTime assignmentDeadline(JsonNode root) {
        return root.has("newAssignmentDeadline") ? LearningTaskDraftJson.time(root.get("newAssignmentDeadline")) : null;
    }

    public static Boolean restore(JsonNode root) {
        if (!root.has("restoreUnstartedRevoked")) return null;
        if (!root.get("restoreUnstartedRevoked").isBoolean()) throw invalid("restoreUnstartedRevoked");
        return root.get("restoreUnstartedRevoked").booleanValue();
    }

    public static void closed(JsonNode root, Set<String> fields) {
        if (!root.isObject()) {
            throw invalid("body");
        }
        root.fieldNames().forEachRemaining(name -> {
            if (!fields.contains(name)) {
                throw invalid(name);
            }
        });
    }
}
