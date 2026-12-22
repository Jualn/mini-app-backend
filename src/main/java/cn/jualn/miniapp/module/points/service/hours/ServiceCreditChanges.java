package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts;
import cn.jualn.miniapp.module.points.service.plan.PointsPopulation;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.CreditRevisionReference;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.CreditSelection;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.POINTS_POLICY_MANAGE;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.text;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.fields;
import cn.jualn.miniapp.module.points.service.plan.PointsEligibilityFacts;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.canonical;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ServiceCreditChanges {
    private final ServiceHoursMapper store;
    private final ServiceHoursAuthorization authorization;
    private final ObjectMapper json;

    public static JsonNode parse(ObjectMapper json, String raw) {
        try { return json.readTree(raw); }
        catch (JsonProcessingException error) { throw new IllegalStateException("Unreadable credit evidence",error); }
    }

    public static List<CreditBinding> selection(ServiceHoursMapper store, ObjectMapper json, Item item, JsonNode credit,
                                         boolean requireActive) {
        if (!credit.path("enabled").isBoolean()) throw invalid("credit");
        if (!credit.path("enabled").asBoolean()) {
            fields(credit,"enabled");
            return List.of();
        }
        fields(credit,"enabled","revisions");
        var refs = credit.path("revisions");
        if (!refs.isArray() || refs.isEmpty()) throw invalid("revisions");
        var plans = new HashSet<String>();
        var result = new ArrayList<CreditBinding>();
        for (var ref : refs) {
            fields(ref,"planId","revisionId","project");
            var plan = id(ref,"planId");
            var revision = id(ref,"revisionId");
            if (!plans.add(plan)) throw invalid("planId");
            result.add(validateRevision(store, json, item.organization(), item.category(),
                    new CreditRevisionReference(plan, revision, ref.has("project") ? text(ref, "project", 55) : null),
                    requireActive));
        }
        return result;
    }

    public static CreditBinding validateRevision(ServiceHoursMapper store, ObjectMapper json, String organization,
                                                 String category, CreditRevisionReference ref, boolean requireActive) {
        var project = ref.project() == null ? category : ref.project();
        var rule = store.creditRule(ref.revisionId());
        if (rule == null || !rule.planId().equals(ref.planId()) || !organization.equals(rule.organization())) throw missing();
        if (requireActive && !"ACTIVE".equals(rule.status())) throw conflict("points-policy-mismatch","制度已停用");
        var policy = parse(json, rule.policy());
        boolean supported = false;
        for (var candidate : policy.path("rules")) {
            if (project.equals(candidate.path("project").asText())
                    && category.equals(candidate.path("source").asText(project))) supported = true;
        }
        if (!supported) throw conflict("points-policy-mismatch","规则来源与事项类别不符");
        return new CreditBinding(ref.planId(), ref.revisionId(), project, null);
    }

    /** Explicit service_item.credit persistence shape; optional project and revision order are retained. */
    public static String activityCreditJson(ObjectMapper json, CreditSelection credit) {
        var document = json.createObjectNode().put("enabled", credit.enabled());
        if (credit.enabled()) {
            var revisions = document.putArray("revisions");
            for (var ref : credit.revisions()) {
                var revision = revisions.addObject().put("planId", ref.planId()).put("revisionId", ref.revisionId());
                if (ref.project() != null) revision.put("project", ref.project());
            }
        }
        return document.toString();
    }

    public static JsonNode current(ServiceHoursMapper store, ObjectMapper json, Item item) {
        var raw = store.credit(item.id());
        if (raw != null) return parse(json,raw);
        var refs = store.bindings(item.id()).stream().map(b -> wire("planId",b.planId(),"revisionId",b.revisionId(),
                "project",b.project())).distinct().toList();
        return legacyCredit(json, refs);
    }

    static Map<String, JsonNode> pageCredits(ServiceHoursMapper store, ObjectMapper json, List<ListedItem> items) {
        var legacy = items.stream().filter(row -> row.credit() == null).map(ListedItem::id).toList();
        var refs = new HashMap<String, List<Map<String, Object>>>();
        if (!legacy.isEmpty()) {
            for (var row : store.itemRevisions(legacy)) {
                refs.computeIfAbsent(row.itemId(), ignored -> new ArrayList<>()).add(
                        wire("planId", row.planId(), "revisionId", row.revisionId(), "project", row.project()));
            }
        }
        var credits = new HashMap<String, JsonNode>();
        for (var row : items) {
            credits.put(row.id(), row.credit() == null
                    ? legacyCredit(json, refs.getOrDefault(row.id(), List.of())) : parse(json, row.credit()));
        }
        return credits;
    }

    private static JsonNode legacyCredit(ObjectMapper json, List<?> refs) {
        return json.valueToTree(wire("enabled",!refs.isEmpty(),"revisions",refs.isEmpty() ? null : refs));
    }

    static void bind(ServiceHoursMapper store, ObjectMapper json, Item item, String record) {
        var raw = store.credit(item.id());
        if (raw == null) return;
        var bindings = selection(store, json, item, parse(json, raw), false);
        bindRecords(store, List.of(record), bindings);
    }

    private static void bindRecords(ServiceHoursMapper store, List<String> records, List<CreditBinding> selected) {
        var rows = new ArrayList<CreditBinding>();
        for (var record : records) {
            for (var ref : selected) {
                rows.add(new CreditBinding(ref.planId(), ref.revisionId(), ref.project(), record));
                if (rows.size() == 250) {
                    store.bindCredits(List.copyOf(rows));
                    rows.clear();
                }
            }
        }
        if (!rows.isEmpty()) store.bindCredits(rows);
    }

    public JsonNode change(long actor, String itemId, String key, JsonNode body, boolean apply) {
        var decision = authorization.begin(actor);
        var item = store.item(itemId,true);
        if (item == null) throw missing();
        authorization.requireWrite(decision,item.organization(),POINTS_POLICY_MANAGE);
        return PointsCommandReceipts.execute(store,json,actor,"ADMIN",apply ? "service-credit-apply" : "service-credit-preview",
                itemId,key,body,() -> evaluate(actor,item,body,apply),true);
    }

    private Map<String,Object> evaluate(long actor, Item item, JsonNode body, boolean apply) {
        CreditPreview prior = null;
        JsonNode proposal = body;
        if (apply) {
            fields(body,"previewId");
            prior = store.creditPreview(id(body,"previewId"));
            if (prior == null || prior.actor() != actor || !item.id().equals(prior.itemId())) throw missing();
            if (prior.appliedAt() != null || !store.now().isBefore(prior.expiresAt())) throw expired();
            proposal = parse(json,prior.proposal());
        }
        fields(proposal,"credit","reason");
        text(proposal,"reason",2000);
        var after = proposal.path("credit");
        var selected = selection(store,json,item,after,true);
        var facts = store.creditFacts(item.id());
        var before = current(store,json,item);
        var reports = new TreeSet<String>();
        var plans = new TreeSet<String>();
        var blockers = new LinkedHashSet<String>();
        var versions = new ArrayList<Object>();
        var existing = store.bindings(item.id());
        existing.forEach(b -> plans.add(b.planId()));
        selected.forEach(b -> plans.add(b.planId()));
        if (!"ACTIVE".equals(item.status())) blockers.add("事项已取消");
        var periods = facts.stream().map(fact -> new CreditPeriod(fact.day(), fact.through())).distinct().toList();
        var planIds = List.copyOf(plans);
        for (int i = 0; i < planIds.size(); i += 100) {
            for (int j = 0; j < periods.size(); j += 100) {
                reports.addAll(store.affectedReports(item.organization(), planIds.subList(i, Math.min(i + 100, planIds.size())),
                        periods.subList(j, Math.min(j + 100, periods.size()))));
            }
        }
        var eligibility = new PointsEligibilityFacts(store);
        var effective = facts.stream().filter(f -> "EFFECTIVE".equals(f.state())).toList();
        eligibility.load(effective.stream().map(f -> PointsEligibilityFacts.key(f.person(), item.organization(), f.day(), f.through(), null)).toList());
        var rules = new HashMap<String, CreditRule>();
        var settingsByRevision = new HashMap<String, JsonNode>();
        for (var fact : effective) {
            var evidence = eligibility.get(PointsEligibilityFacts.key(fact.person(), item.organization(), fact.day(), fact.through(), null));
            var profile = evidence.profile();
            boolean member = evidence.member();
            versions.add(Arrays.asList(fact.id(),profile,member));
            for (var ref : selected) {
                var rule = rules.computeIfAbsent(ref.revisionId(), store::creditRule);
                var settings = settingsByRevision.computeIfAbsent(ref.revisionId(), id -> parse(json, rule.policy()).path("settings"));
                if (fact.day().isBefore(rule.effectiveFrom())) blockers.add("事项发生日早于制度生效日");
                if (!member || !PointsPopulation.matches(settings.path("population"),fact.person(),profile)) blockers.add("人员资格不匹配或待核实");
                if (!evidence(item.category(),settings,fact.source(),fact.registrationId(),item.activityId()))
                    blockers.add("缺少报名或排班依据");
            }
        }
        var impact = wire("before",before,"after",after,"affectedPeople",facts.stream().map(CreditFact::person).distinct().count(),
                "affectedRecords",facts.size(),"affectedReports",reports.size(),"conflicts",blockers);
        var digest = hash(canonical(json.valueToTree(List.of(item,store.creditVersion(item.id()),facts,existing,
                versions,reports,impact))).toString());
        if (apply) {
            if (!blockers.isEmpty() || !digest.equals(prior.evidenceDigest()) || store.applyCredit(prior.id(),store.now()) != 1)
                throw expired();
            store.deactivateCredit(item.id());
            store.setCredit(item.id(),after.toString());
            bindRecords(store, facts.stream().map(CreditFact::id).toList(), selected);
        } else if (blockers.isEmpty()) {
            var preview = id();
            var expires = store.now().plusMinutes(10);
            store.previewCredit(new CreditPreview(preview,item.id(),actor,proposal.toString(),
                    json.valueToTree(impact).toString(),digest,expires,null));
            impact.put("previewId",preview);
            impact.put("expiresAt",wireTime(expires));
        }
        return impact;
    }

    public static boolean evidence(String category, JsonNode settings, String source, Long registration, Long activity) {
        if (settings.isMissingNode()) return true;
        if ("DUTY_SERVICE".equals(category)) return "PERSON_SELECTION".equals(source);
        if ("VOLUNTEERING".equals(category) && "HOST_NOTICE_SELF_REGISTRATION_ATTENDANCE"
                .equals(settings.path("volunteerEvidence").asText()))
            return activity != null && registration != null && "ACTIVITY_REGISTRATION".equals(source);
        return true;
    }

    private static RuntimeException expired() { return conflict("points-stale-version","影响范围已变化或预览过期，请重新预览"); }
}
