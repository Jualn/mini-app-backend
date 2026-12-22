package cn.jualn.miniapp.module.points.service.hours;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;
import static cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts.execute;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonInclude;
import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.denied;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.state;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.numericId;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.stringId;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.text;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.choice;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.fields;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.shanghaiDate;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.category;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.CATEGORIES;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.view;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.matching;

/** Maintains the item and session calendar; does not own roster or recognized records. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ServiceSchedule {
    private static final Duty[] ITEM_READ = {SERVICE_ITEM_MANAGE, SERVICE_ROSTER_MANAGE, SERVICE_HOURS_RECOGNIZE,
            SERVICE_RECORD_CORRECT, SERVICE_RECORD_IMPORT, POINTS_POLICY_MANAGE};
    private final ServiceHoursMapper store;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ActivityServiceAttendanceAccess activities;
    private final ObjectMapper json;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ItemDetail(String itemId, String organizationId, String category, String title,
                             String activityId, String status, String createdAt, ItemCredit credit) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ItemCredit(boolean enabled, List<ItemCreditRevision> revisions) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ItemCreditRevision(String planId, String revisionId, String project) {}

    private ItemDetail itemDetail(Item item) {
        return itemDetail(item, ServiceCreditChanges.current(store, json, item));
    }

    private ItemDetail itemDetail(Item item, JsonNode credit) {
        return new ItemDetail(item.id(), item.organization(), item.category(), item.title(), stringId(item.activityId()),
                item.status(), wireTime(item.createdAt()), json.convertValue(credit, ItemCredit.class));
    }

    public PageResult<ItemDetail> items(long actor, String organization, String category, int limit, String cursor) {
        var decision = authorization.decision(actor);
        var page = page("service-items", actor, limit, cursor, organization, category);
        var scopes = new ArrayList<ItemScope>();
        for (var type : category == null ? CATEGORIES : Set.of(category(category))) {
            var scope = authorization.availableScope(decision, matching(ITEM_READ, type));
            if (scope.isEmpty() || organization != null && !scope.includes(organization)) continue;
            scopes.add(new ItemScope(type, scope.filter(organization)));
        }
        if (scopes.isEmpty()) throw denied();
        var window = page.fromWindow(store.items(scopes, page.offset(), page.fetch()));
        var credits = ServiceCreditChanges.pageCredits(store, json, window.items());
        return new PageResult<>(window.items().stream()
                .map(row -> itemDetail(row.item(), credits.get(row.id()))).toList(), window.nextCursor());
    }

    public ItemDetail item(long actor, String itemId) {
        var item = ServiceSessionFacts.item(store, itemId, false);
        var scope = authorization.read(actor, matching(ITEM_READ,item.category()));
        scope.require(item.organization());
        return itemDetail(item);
    }

    private Map<String,Object> itemView(Item item) {
        var result = view(item);
        result.put("credit", ServiceCreditChanges.current(store,json,item));
        return result;
    }

    public JsonNode createItem(long actor, String key, JsonNode body) {
        fields(body, "organizationId", "category", "title", "activityId", "credit");
        String organization = id(body, "organizationId");
        Decision decision = authorization.begin(actor);
        String category = choice(body, "category", CATEGORIES);
        authorization.requireWrite(decision, organization, SERVICE_ITEM_MANAGE, ServiceHoursAuthorization.coordinator(category));
        String title = text(body, "title", 200);
        Long activity = body.has("activityId") ? numericId(id(body, "activityId")) : null;
        if (activity != null && "DUTY_SERVICE".equals(category)) throw invalid("activityId");
        return execute(store, json, actor, "ADMIN", "create-item", "", key, body, () -> {
            people.requireOrganization(organization);
            if (activity != null) {
                activities.requireNotCancelled(activity, true);
                if (store.ownedActivity(activity)) throw state("组织活动须使用发布时建立的参与事项");
                authorization.requireWrite(decision,organization,SERVICE_ITEM_MANAGE);
            }
            var item = new Item(id(), organization, category, title, activity, "ACTIVE", store.now());
            var credit = body.has("credit") ? body.get("credit") : json.createObjectNode().put("enabled",false);
            ServiceCreditChanges.selection(store,json,item,credit,true);
            store.insertItem(item, actor);
            store.setCredit(item.id(),credit.toString());
            return itemView(item);
        }, false);
    }

    public JsonNode cancelItem(long actor, String itemId, String key) {
        Decision decision = authorization.begin(actor);
        var item = ServiceSessionFacts.item(store, itemId, true);
        authorization.requireWrite(decision, item.organization(), SERVICE_ITEM_MANAGE, ServiceHoursAuthorization.coordinator(item.category()));
        return execute(store, json, actor, "ADMIN", "cancel-item", itemId, key, null, () -> {
            store.cancelItem(itemId);
            return view(ServiceSessionFacts.item(store, itemId, false));
        }, false);
    }

    public Map<String,Object> sessions(long actor, String itemId, int limit, String cursor) {
        var item = ServiceSessionFacts.item(store, itemId, false);
        authorization.read(actor, matching(ITEM_READ,item.category())).require(item.organization());
        var page = page("service-sessions", actor, limit, cursor, itemId);
        return page.result(store.sessions(itemId, page.offset(), page.fetch()).stream().map(this::sessionView).toList());
    }

    public Map<String,Object> session(long actor, String sessionId) {
        var session = ServiceSessionFacts.session(store, sessionId);
        var parent = ServiceSessionFacts.item(store, session.itemId(), false);
        authorization.read(actor, matching(ITEM_READ,parent.category())).require(parent.organization());
        return sessionView(session);
    }

    private Map<String,Object> sessionView(Session session) {
        var result = view(session);
        if (!"ACTIVE".equals(session.status())) return result;
        var credit = store.credit(session.itemId());
        int days = Integer.MAX_VALUE;
        if (credit != null) {
            for (var ref : ServiceCreditChanges.parse(json,credit).path("revisions")) {
                var rule = store.creditRule(ref.path("revisionId").asText());
                if (rule==null) throw new IllegalStateException("Missing credit revision");
                days = Math.min(days,ServiceCreditChanges.parse(json,rule.policy()).at("/settings/recognitionWorkdays").asInt(3));
            }
        }
        if (days == Integer.MAX_VALUE) days = 3;
        var due = session.through();
        while (days>0) {
            due = due.plusDays(1);
            if (due.getDayOfWeek().getValue()<=5) days--;
        }
        result.put("recognitionDueOn",due);
        result.put("recognitionStatus",!store.pendingRecognition(session.id()) ? "COMPLETED" :
                shanghaiDate(store.now()).isAfter(due) ? "OVERDUE" : "PENDING");
        return result;
    }

    public JsonNode createSession(long actor, String itemId, String key, JsonNode body) {
        fields(body, "title", "date", "attendanceRule");
        Decision decision = authorization.begin(actor);
        var item = ServiceSessionFacts.item(store, itemId, true);
        authorization.requireWrite(decision, item.organization(), SERVICE_ITEM_MANAGE, ServiceHoursAuthorization.coordinator(item.category()));
        var session = ServiceSessionArrangement.decode(itemId, body);
        return execute(store, json, actor, "ADMIN", "create-session", itemId, key, body, () -> {
            ServiceSessionFacts.active(activities, item, null);
            var credit = store.credit(item.id());
            if (credit!=null) {
                for (var ref : ServiceCreditChanges.parse(json,credit).path("revisions"))
                    if (store.creditRule(ref.path("revisionId").asText()).effectiveFrom().isAfter(session.from())) throw invalid("date");
            }
            store.insertSession(session, actor);
            return sessionView(session);
        }, false);
    }

    public JsonNode cancelSession(long actor, String sessionId, String key) {
        Decision decision = authorization.begin(actor);
        var context = ServiceSessionFacts.locked(store, activities, sessionId);
        authorization.requireWrite(decision, context.item().organization(), SERVICE_ITEM_MANAGE,
                ServiceHoursAuthorization.coordinator(context.item().category()));
        return execute(store, json, actor, "ADMIN", "cancel-session", sessionId, key, null, () -> {
            store.cancelSession(sessionId);
            return view(ServiceSessionFacts.session(store, sessionId));
        }, false);
    }

}
