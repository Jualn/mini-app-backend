package cn.jualn.miniapp.module.learningtask.web.audience;

import cn.jualn.miniapp.module.learningtask.web.audience.AudienceSelectionRequest.Filter;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.web.TaskRequestJson.*;

public final class AudienceSelectionJson {
    private AudienceSelectionJson() {}

    public static AudienceSelectionRequest audience(JsonNode node) {
        object(node, "audience", Set.of("persons", "accounts"));
        if (!node.has("persons") && !node.has("accounts")) throw invalid("audience");
        AudienceSelectionRequest.Persons persons = null;
        AudienceSelectionRequest.Accounts accounts = null;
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
            var groups = new ArrayList<AudienceSelectionRequest.OrganizationSelection>();
            if (p.has("organizationSelections")) {
                var values = p.get("organizationSelections");
                if (!values.isArray() || values.isEmpty() || values.size() > 100) throw invalid("audience/persons/organizationSelections");
                var organizations = new HashSet<String>();
                for (var group : values) {
                    object(group, "audience/persons/organizationSelections", Set.of("organizationId", "personIds"));
                    String organization = id(group.get("organizationId"), "audience/persons/organizationSelections/organizationId");
                    var members = strings(group.get("personIds"), "audience/persons/organizationSelections/personIds", 1, 1000, 128);
                    if (!organizations.add(organization) || !ids.containsAll(members)) throw invalid("audience/persons/organizationSelections");
                    groups.add(new AudienceSelectionRequest.OrganizationSelection(organization, members));
                }
            }
            persons = new AudienceSelectionRequest.Persons(ids, List.copyOf(filters), scope, List.copyOf(groups));
        }
        if (node.hasNonNull("accounts")) {
            var a = node.get("accounts");
            object(a, "audience/accounts", Set.of("userIds"));
            accounts = new AudienceSelectionRequest.Accounts(strings(a.get("userIds"), "audience/accounts/userIds", 1, 1000, 128));
        }
        return new AudienceSelectionRequest(persons, accounts);
    }

    private static List<String> dimension(JsonNode filter, String name) {
        return filter.has(name) ? strings(filter.get(name), "audience/filters/" + name, 1, 1000, 128) : List.of();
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
}
