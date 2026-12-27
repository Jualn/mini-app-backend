package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.CreditRule;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;

import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;

/** Read projection of the exact selected revisions; never substitutes a current policy or calculates earned points. */
final class ServiceCreditSummaries {
    private ServiceCreditSummaries() {}

    static List<Map<String,Object>> read(ServiceHoursMapper store,ObjectMapper json,String organization,String category,JsonNode credit) {
        if (!credit.path("enabled").asBoolean()) return List.of();
        var refs=credit.path("revisions");
        var ids=new LinkedHashSet<String>();
        for (var ref:refs) ids.add(ref.path("revisionId").asText());
        var requested=new ArrayList<>(ids);
        var rows=new HashMap<String,CreditRule>();
        for(int i=0;i<requested.size();i+=100) {
            for(var row:store.boundCreditRules(organization,requested.subList(i,Math.min(i+100,requested.size())))) {
                if(organization.equals(row.organization())) rows.put(row.revisionId(),row);
            }
        }
        var result=new ArrayList<Map<String,Object>>();
        for(var ref:refs) {
            var plan=ref.path("planId").asText();
            var revision=ref.path("revisionId").asText();
            var project=ref.path("project").asText(category);
            var row=rows.get(revision);
            var rule=row!=null&&plan.equals(row.planId())&&row.name()!=null&&!row.name().isBlank()
                    ? rule(json,row.policy(),category,project):null;
            result.add(rule==null
                    ?wire("planId",plan,"revisionId",revision,"project",project,"status","UNAVAILABLE")
                    :wire("planId",plan,"revisionId",revision,"project",project,"status","AVAILABLE",
                        "displayName",row.name(),"rule",rule));
        }
        return result;
    }

    private static boolean positive(JsonNode value) { return value.isIntegralNumber()&&value.canConvertToInt()&&value.asInt()>0; }
    private static boolean decimal(JsonNode value) { return value.isTextual()&&value.asText().matches("(0|[1-9][0-9]*)\\.[0-9]{2}"); }

    private static Map<String,Object> rule(ObjectMapper json,String raw,String category,String project) {
        if(raw==null) return null;
        try {
            var policy=json.readTree(raw);
            if(policy==null) return null;
            for(var rule:policy.path("rules")) {
                if(!project.equals(rule.path("project").asText()) ||
                        !category.equals(rule.path("source").asText(project))) continue;
                if(Set.of("DUTY_SERVICE","VOLUNTEERING").contains(category)&&category.equals(project)&&"AGGREGATE_MINUTES".equals(rule.path("kind").asText())) {
                    var minutes=rule.path("minutesPerPoint");
                    if(minutes.isIntegralNumber()&&minutes.canConvertToInt()&&minutes.asInt()>0)
                        return wire("project",project,"kind","AGGREGATE_MINUTES","minutesPerPoint",minutes.asInt());
                } else if("SOCIAL_PRACTICE".equals(category)&&category.equals(project)&&"PER_OCCURRENCE".equals(rule.path("kind").asText())) {
                    var threshold=rule.path("thresholdMinutes"); var minutes=rule.path("minutesPerPoint");
                    if(positive(threshold)&&positive(minutes)&&decimal(rule.path("basePoints"))&&decimal(rule.path("maxPoints")))
                        return wire("project",project,"kind","PER_OCCURRENCE","basePoints",rule.path("basePoints").asText(),
                                "thresholdMinutes",threshold.asInt(),"minutesPerPoint",minutes.asInt(),"maxPoints",rule.path("maxPoints").asText());
                } else if(project.matches("CUSTOM_[A-Z0-9_]{1,48}")&&"FIXED_PER_COMPLETION".equals(rule.path("kind").asText())) {
                    var name=rule.path("name"); var points=rule.path("points");
                    if(name.isTextual()&&!name.asText().isBlank()&&name.asText().length()<=100&&points.isTextual()&&
                            points.asText().matches("(0|[1-9][0-9]*)\\.[0-9]{2}"))
                        return wire("project",project,"kind","FIXED_PER_COMPLETION","source",category,
                            "name",name.asText(),"points",points.asText());
                }
            }
        } catch(JsonProcessingException ignored) {
            // A missing/unreadable historical policy cannot describe this binding faithfully.
        }
        return null;
    }
}
