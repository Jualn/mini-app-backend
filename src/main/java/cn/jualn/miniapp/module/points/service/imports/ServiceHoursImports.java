package cn.jualn.miniapp.module.points.service.imports;

import cn.jualn.miniapp.module.points.service.hours.ServiceHoursService;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.export.ServiceHoursWorkbook;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.access.ServiceImportPersonFacts;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.ImportBatch;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.ImportRow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.SERVICE_RECORD_IMPORT;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.*;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.canonical;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.CATEGORIES;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ServiceHoursImports {
    private static final Set<String> FORMATS = Set.of("STANDARD", "LEGACY_VOLUNTEERING", "LEGACY_DUTY");
    private static final String SOURCE_STUDENT_NUMBER = "SOURCE_STUDENT_NUMBER";
    private static final String EXACT_NAME_CLASS = "EXACT_NAME_CLASS";
    private static final Set<String> EXACT_LOOKUPS = Set.of(SOURCE_STUDENT_NUMBER, EXACT_NAME_CLASS);

    private final ServiceHoursMapper store;
    private final ServiceHoursService core;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ServiceImportPersonFacts identifiers;
    private final ObjectMapper json;

    public byte[] template(long actor) {
        authorization.read(actor, SERVICE_RECORD_IMPORT);
        return ServiceHoursWorkbook.template();
    }

    public JsonNode preview(long actor, String key, byte[] workbook, String format, String organization, JsonNode period,
                     String session) {
        if (!FORMATS.contains(format) || workbook.length == 0 || workbook.length > 20 * 1024 * 1024)
            throw invalid("file");
        authorization.requireWrite(authorization.begin(actor), organization, SERVICE_RECORD_IMPORT);
        if (session != null && !"STANDARD".equals(format)) throw invalid("sessionId");
        LocalDate from = null;
        LocalDate through = null;
        if (period != null) {
            fields(period, "from", "through");
            from = date(text(period, "from", 10), "from");
            through = date(text(period, "through", 10), "through");
            checkRange(from, through);
        }
        if ("LEGACY_DUTY".equals(format) && from == null) throw invalid("period");
        var fingerprint = json.valueToTree(wire("format", format, "organizationId", organization, "period", period,
                "sessionId", session, "fileHash", hash(java.util.Base64.getEncoder().encodeToString(workbook))));
        LocalDate periodFrom = from;
        LocalDate periodThrough = through;
        var response = core.command(actor, "ADMIN", "preview-import", "", key, fingerprint, () -> {
            if (people.organizationFact(organization) == null) throw missing();
            var now = store.now();
            String batchId = id();
            var source = ServiceImportWorkbook.read(workbook, format, periodFrom, periodThrough);
            var rows = new ArrayList<ImportRow>(source.size());
            var seen = new HashSet<String>();
            var memberships = new HashMap<DateSpan, ImportMembers>();
            for (var raw : source) {
                String rowId = id();
                var row = (ObjectNode) json.valueToTree(wire("rowId", rowId, "sheet", raw.sheet(), "row", raw.row(),
                        "column", raw.column(), "sourceName", trimToLimit(raw.name()), "sourceClass", trimToLimit(raw.majorClass()),
                        "category", CATEGORIES.contains(raw.category() == null ? "" : raw.category()) ? raw.category() : null,
                        "title", trimToLimit(raw.title()), "occurrence", raw.from() == null || raw.through() == null
                                || raw.from().isAfter(raw.through()) ? null : occurrence(raw.from(), raw.through(), raw.ordinal()),
                        "minutes", raw.minutes(), "sessionId", session));
                byte[] student = null;
                if (raw.invalid() != null) {
                    status(row, "INVALID", raw.invalid());
                } else {
                    if (raw.student() != null) student = identifiers.protectStudentNumber(rowId, raw.student());
                    String person = match(organization, row, raw.student(), memberships);
                    if (person != null) row.put("personId", person);
                    evaluate(organization, format, row, memberships, false);
                    if ("NEW".equals(row.path("status").asText()) && !seen.add(factKey(row))) {
                        status(row, "POSSIBLE_DUPLICATE", "同一批存在重复候选");
                    }
                }
                rows.add(new ImportRow(rowId, row.toString(), student, false, null, null, null));
            }
            var batch = new ImportBatch(batchId, organization, format, 1, "PREVIEW", now.plusHours(1), rows.size());
            store.insertImport(batch, actor);
            for (int start = 0; start < rows.size(); start += 250) {
                var chunk = new ArrayList<ServiceHoursMapper.PositionedImportRow>();
                for (int index = start; index < Math.min(rows.size(), start + 250); index++) {
                    chunk.add(new ServiceHoursMapper.PositionedImportRow(index + 1, rows.get(index)));
                }
                store.insertImportRows(batchId, chunk);
            }
            return view(batch);
        });
        var current = batch(response.path("importId").asText(), false);
        authorization.read(actor, SERVICE_RECORD_IMPORT).require(current.organization());
        if (!current.expires().isAfter(store.now())) throw notCommittable();
        return response;
    }

    public Map<String,Object> get(long actor, String importId) {
        var batch = authorized(actor, importId);
        return view(batch);
    }

    public Map<String,Object> rows(long actor, String importId, int limit, String cursor) {
        var batch = authorized(actor, importId);
        if (!batch.expires().isAfter(store.now())) throw notCommittable();
        var page = page("service-import-rows", actor, limit, cursor, importId);
        return page.result(store.importRows(importId, page.offset(), page.fetch()).stream()
                .map(row -> json.<Map<String,Object>>convertValue(parse(row.representation()),
                        new com.fasterxml.jackson.core.type.TypeReference<>() {})).toList());
    }

    public Map<String,Object> personOptions(long actor, String importId, String rowId, String keyword,
                                            int limit, String cursor, String lookup, String exactName, String majorClass) {
        var scope = authorization.read(actor, SERVICE_RECORD_IMPORT);
        var batch = batch(importId, false);
        scope.require(batch.organization());
        if (!"PREVIEW".equals(batch.status()) || !batch.expires().isAfter(store.now())) throw notCommittable();
        var input = store.importRow(importId, rowId);
        if (input == null) throw missing();
        var row = parse(input.representation());
        if ("INVALID".equals(row.path("status").asText())) throw notCommittable();
        people.lock(false);
        if (lookup != null) {
            if (keyword != null) throw invalid("keyword");
            if (cursor != null) throw invalid("cursor");
            var page = page("service-import-person-options", actor, limit, null, importId, rowId);
            String person = exactPerson(input, lookup, exactName, majorClass);
            if (person == null || people.historicallyBound(person, actor)) return page.result(List.of());
            String name = people.personName(person);
            if (name == null) return page.result(List.of());
            return page.result(List.of(wire("personId", person, "displayName", name,
                    "majorClass", people.registeredClass(person))));
        }
        if (exactName != null || majorClass != null) throw invalid("lookup");
        if (keyword != null && keyword.length() > 100) throw invalid("keyword");
        String term = keyword == null || keyword.isBlank() ? null : keyword.strip();
        var page = page("service-import-person-options", actor, limit, cursor, importId, rowId, term);
        Period span = period(row);
        return page.result(people.historicalMemberOptions(batch.organization(), start(span.from()),
                        start(span.through().plusDays(1)), actor, term, page.offset(), page.fetch())
                .stream().map(option -> wire("personId", option.personId(), "displayName", option.displayName(),
                        "majorClass", option.majorClass())).toList());
    }

    public JsonNode resolve(long actor, String importId, String key, JsonNode body) {
        fields(body, "expectedVersion", "rows");
        var decision = authorization.begin(actor);
        var batch = batch(importId, true);
        authorization.requireWrite(decision, batch.organization(), SERVICE_RECORD_IMPORT);
        if (!batch.expires().isAfter(store.now()) || !"PREVIEW".equals(batch.status())) throw notCommittable();
        return core.command(actor, "ADMIN", "resolve-import", importId, key, body, () -> {
            requireVersion(batch, body);
            var seen = new HashSet<String>();
            var memberships = new HashMap<DateSpan, ImportMembers>();
            var inputs = array(body, "rows");
            var savedRows = selectedRows(importId, inputs.stream().map(input -> input.path("rowId"))
                    .filter(JsonNode::isTextual).map(JsonNode::textValue).filter(id -> id.length() <= 128).toList());
            for (var input : inputs) {
                fields(input, "rowId", "personId", "sessionId", "manualVerification");
                String rowId = id(input, "rowId");
                if (!seen.add(rowId) || (!input.has("personId") && !input.has("sessionId"))) throw invalid("rowId");
                if (input.has("manualVerification") && !input.has("personId")) throw invalid("personId");
                var previous = row(savedRows, rowId);
                var row = parse(previous.representation());
                if ("INVALID".equals(row.path("status").asText())) throw notCommittable();
                if (input.has("sessionId")) row.put("sessionId", id(input, "sessionId"));
                var selected = resolvePerson(actor, batch, previous, input, row, memberships);
                store.updateImportRow(importId, selected);
            }
            if (store.updateImport(batch, "PREVIEW") != 1) throw importStale();
            return view(batch(importId, false));
        });
    }

    private ImportRow resolvePerson(long actor, ImportBatch batch, ImportRow previous, JsonNode input, ObjectNode row,
                                    Map<DateSpan, ImportMembers> memberships) {
        boolean manuallyMatched = previous.manuallyMatched();
        String reference = previous.verificationReference();
        Long verifiedBy = previous.verifiedBy();
        var verifiedAt = previous.verifiedAt();
        if (input.has("personId")) {
            String person = id(input, "personId");
            reference = null;
            var verification = input.get("manualVerification");
            if (verification == null) {
                manuallyMatched = members(batch.organization(), period(row), memberships).ids().contains(person);
            } else {
                String lookup = choice(verification, "lookup", EXACT_LOOKUPS);
                String suppliedReference = text(verification, "sourceReference", 2000);
                String exactName = null;
                String majorClass = null;
                if (EXACT_NAME_CLASS.equals(lookup)) {
                    fields(verification, "lookup", "sourceReference", "exactName", "majorClass");
                    exactName = text(verification, "exactName", 100);
                    majorClass = text(verification, "majorClass", 200);
                } else {
                    fields(verification, "lookup", "sourceReference");
                }
                manuallyMatched = person.equals(exactPerson(previous, lookup, exactName, majorClass))
                        && people.personName(person) != null;
                if (manuallyMatched) reference = suppliedReference;
            }
            manuallyMatched = manuallyMatched && !people.historicallyBound(person, actor);
            if (manuallyMatched) {
                row.put("personId", person);
            } else {
                row.remove("personId");
                reference = null;
            }
            verifiedBy = reference == null ? null : actor;
            verifiedAt = reference == null ? null : store.now();
        }
        evaluate(batch.organization(), batch.format(), row, memberships, reference != null);
        return new ImportRow(previous.id(), row.toString(), previous.student(), manuallyMatched,
                reference, verifiedBy, verifiedAt);
    }

    public JsonNode commit(long actor, String importId, String key, JsonNode body) {
        fields(body, "expectedVersion", "rowIds");
        var decision = authorization.begin(actor);
        var batch = batch(importId, true);
        authorization.requireWrite(decision, batch.organization(), SERVICE_RECORD_IMPORT);
        return core.command(actor, "ADMIN", "commit-import", importId, key, body, () -> {
            var now = store.now();
            if (!"PREVIEW".equals(batch.status()) || !batch.expires().isAfter(now)) throw notCommittable();
            requireVersion(batch, body);
            var selected = selected(body);
            var savedRows = selectedRows(importId, selected);
            var candidates = new ArrayList<ObjectNode>(selected.size());
            var memberships = new HashMap<DateSpan, ImportMembers>();
            var seen = new HashSet<String>();
            for (String rowId : selected) {
                var saved = row(savedRows, rowId);
                var row = parse(saved.representation());
                if (!"NEW".equals(row.path("status").asText())) throw notCommittable();
                String person = id(row, "personId");
                if (!saved.manuallyMatched()) {
                    String student = saved.student() == null ? null
                            : identifiers.readStudentNumber(rowId, saved.student());
                    if (!person.equals(match(batch.organization(), row, student, memberships))) throw importStale();
                }
                authorization.independentActor(actor, person);
                evaluate(batch.organization(), batch.format(), row, memberships, saved.verificationReference() != null);
                if (!"NEW".equals(row.path("status").asText()) || !seen.add(factKey(row))) throw importStale();
                candidates.add(row);
            }
            var sessions = new HashMap<String,Context>();
            var result = new ArrayList<Map<String,Object>>();
            for (var row : candidates) {
                String person = id(row, "personId");
                String category = id(row, "category");
                Period span = period(row);
                Context context;
                if (row.has("sessionId")) {
                    context = core.locked(id(row, "sessionId"));
                } else {
                    context = sessions.computeIfAbsent(sessionKey(row), ignored -> core.createOffline(actor,
                            batch.organization(), category, text(row, "title", 200), span.from(), span.through(), span.ordinal(), now));
                }
                core.ready(context, now);
                var participant = store.participant(context.session().id(), person);
                if (participant == null) participant = core.insertManualParticipant(actor, context, person, "IMPORT");
                if (participant.recordId() != null || "REMOVED".equals(participant.state())) throw importStale();
                var fact = core.recognize(actor, participant, "IMPORT", positiveInt(row, "minutes"),
                        "核实工作簿导入", now, null, importId);
                store.importSource(sourceKey(batch.organization(), batch.format(), row), fact.id(), importId, id(row, "rowId"));
                result.add(ServiceHoursService.view(fact));
            }
            if (store.updateImport(batch, "COMMITTED") != 1) throw importStale();
            return wire("importId", importId, "records", result);
        });
    }

    private void evaluate(String organization, String format, ObjectNode row, Map<DateSpan, ImportMembers> memberships,
                          boolean verified) {
        row.remove("matchingRecordIds");
        String person = row.path("personId").asText(null);
        if (person == null || !(verified ? people.personName(person) != null
                : members(organization, period(row), memberships).ids().contains(person))) {
            status(row, "UNMATCHED_PERSON", "请从同期成员中选人，或根据原始服务名单人工核对已有人员档案");
            return;
        }
        Period span = period(row);
        if (span.through().isAfter(shanghaiDate(store.now()))) {
            status(row, "INVALID", "服务尚未发生");
            return;
        }
        String source = store.sourceRecord(sourceKey(organization, format, row));
        if (source != null) {
            row.putArray("matchingRecordIds").add(source);
            status(row, "EXISTS", "导入来源已登记");
            return;
        }
        String sessionId = row.path("sessionId").asText(null);
        if (sessionId != null) {
            Context context;
            try {
                context = core.context(sessionId);
            } catch (ContractProblemException failure) {
                if (failure.getStatus() != HttpStatus.NOT_FOUND) throw failure;
                status(row, "POSSIBLE_DUPLICATE", "所选场次不可用");
                return;
            }
            if (!organization.equals(context.item().organization()) || !row.path("category").asText().equals(context.item().category())
                    || !context.session().from().equals(span.from()) || !context.session().through().equals(span.through())
                    || !"ACTIVE".equals(context.item().status()) || !"ACTIVE".equals(context.session().status())) {
                status(row, "POSSIBLE_DUPLICATE", "场次归属、类别、日期或状态不一致");
                return;
            }
            var participant = store.participant(sessionId, person);
            if (participant != null && participant.recordId() != null) {
                row.putArray("matchingRecordIds").add(participant.recordId());
                status(row, "EXISTS", "同一场次人员已有认定历史");
                return;
            }
        }
        if (store.hasRelatedFact(organization, row.path("category").asText(), row.path("title").asText(),
                span.from(), span.through(), span.ordinal(), person, sessionId == null ? "" : sessionId)) {
            status(row, "POSSIBLE_DUPLICATE", "同一人员在该组织及时间范围有服务记录");
        } else {
            status(row, "NEW", null);
        }
    }

    private String match(String organization, ObjectNode row, String student, Map<DateSpan, ImportMembers> memberships) {
        var members = members(organization, period(row), memberships);
        if (student != null) {
            String person = personForStudentNumber(student);
            return members.ids().contains(person) ? person : null;
        }
        String name = row.path("sourceName").asText(null);
        String majorClass = row.path("sourceClass").asText(null);
        if (name == null || majorClass == null) return null;
        return members.unique().get(new NameClass(name, majorClass));
    }

    private String exactPerson(ImportRow row, String lookup, String exactName, String majorClass) {
        return switch (lookup) {
            case SOURCE_STUDENT_NUMBER -> {
                if (exactName != null || majorClass != null) throw invalid("lookup");
                yield row.student() == null ? null
                        : personForStudentNumber(identifiers.readStudentNumber(row.id(), row.student()));
            }
            case EXACT_NAME_CLASS -> {
                if (exactName == null || exactName.isBlank() || exactName.length() > 100) throw invalid("exactName");
                if (majorClass == null || majorClass.isBlank() || majorClass.length() > 200) throw invalid("majorClass");
                yield people.serviceImportPersonByNameAndClass(exactName, majorClass);
            }
            default -> throw invalid("lookup");
        };
    }

    private String personForStudentNumber(String student) {
        try {
            return identifiers.personForStudentNumber(student);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.CONFLICT) return null;
            throw failure;
        }
    }

    private record DateSpan(LocalDate from, LocalDate through) {}
    private record NameClass(String name, String majorClass) {}
    private record ImportMembers(Set<String> ids, Map<NameClass, String> unique) {}

    // Each preview, resolution or commit holds its own Person read gate. Ordinals do not change membership dates.
    private ImportMembers members(String organization, Period period, Map<DateSpan, ImportMembers> cached) {
        return cached.computeIfAbsent(new DateSpan(period.from(), period.through()), span -> {
            var ids = new HashSet<String>();
            var unique = new HashMap<NameClass, String>();
            var ambiguous = new HashSet<NameClass>();
            for (var row : people.importMembers(organization, start(span.from()), start(span.through().plusDays(1)))) {
                if (!ids.add(row.personId()) || row.displayName() == null || row.majorClass() == null) continue;
                var key = new NameClass(row.displayName(), row.majorClass());
                if (unique.putIfAbsent(key, row.personId()) != null) ambiguous.add(key);
            }
            ambiguous.forEach(unique::remove);
            return new ImportMembers(ids, unique);
        });
    }

    private static List<String> selected(JsonNode body) {
        var selected = body.path("rowIds");
        if (!selected.isArray() || selected.isEmpty() || selected.size() > 5000) throw notCommittable();
        var ids = new ArrayList<String>();
        var seen = new HashSet<String>();
        for (var value : selected) {
            if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > 128
                    || !seen.add(value.asText())) throw invalid("rowIds");
            ids.add(value.asText());
        }
        return ids;
    }

    private static void status(ObjectNode row, String status, String reason) {
        row.put("status", status);
        if (reason == null) row.remove("reason");
        else row.put("reason", reason);
    }

    private static String sessionKey(JsonNode row) {
        return row.has("sessionId") ? row.path("sessionId").asText()
                : hash(canonical(row.path("occurrence")) + "|" + row.path("title").asText() + "|" + row.path("category").asText());
    }

    private static String factKey(JsonNode row) {
        return sessionKey(row) + "/" + row.path("personId").asText();
    }

    private static String sourceKey(String organization, String format, JsonNode row) {
        var source = canonical(row.path("occurrence")).toString();
        return hash(String.join("|", organization, format, row.path("sheet").asText(), row.path("category").asText(),
                row.path("title").asText(), source, row.path("personId").asText()));
    }

    private record Period(LocalDate from, LocalDate through, String ordinal) {}
    private static Period period(JsonNode row) {
        var value = row.path("occurrence");
        if ("DATE".equals(value.path("kind").asText())) {
            var date = date(text(value, "date", 10), "date");
            return new Period(date, date, null);
        }
        var period = value.path("period");
        return new Period(date(text(period, "from", 10), "from"), date(text(period, "through", 10), "through"),
                text(value, "sourceOrdinal", 200));
    }

    private ImportBatch authorized(long actor, String id) {
        var batch = batch(id, false);
        authorization.read(actor, SERVICE_RECORD_IMPORT).require(batch.organization());
        if ("PREVIEW".equals(batch.status()) && !batch.expires().isAfter(store.now())) throw notCommittable();
        return batch;
    }

    private ImportBatch batch(String id, boolean lock) {
        var row = store.importBatch(id, lock);
        if (row == null) throw missing();
        return row;
    }

    // Both writers hold the parent import lock. Validate missing rows in request order.
    private Map<String, ImportRow> selectedRows(String batch, List<String> ids) {
        var rows = new HashMap<String, ImportRow>();
        for (int i = 0; i < ids.size(); i += 250) {
            for (var row : store.selectedImportRows(batch, ids.subList(i, Math.min(i + 250, ids.size()))))
                rows.put(row.id(), row);
        }
        return rows;
    }

    private ImportRow row(Map<String, ImportRow> rows, String id) {
        var row = rows.get(id);
        if (row == null) throw notCommittable();
        return row;
    }

    private static void requireVersion(ImportBatch batch, JsonNode body) {
        if (!Long.toString(batch.version()).equals(text(body, "expectedVersion", 128))) throw importStale();
    }

    private static ContractProblemException notCommittable() {
        return ContractProblemException.conflict("service-import-not-committable", "预览已失效或所选行不可提交");
    }

    private static ContractProblemException importStale() {
        return ContractProblemException.conflict("service-import-stale", "预览版本、人员或重复事实已变化");
    }

    private static String trimToLimit(String value) {
        return value == null ? null : value.substring(0, Math.min(200, value.length()));
    }

    private static Map<String,Object> view(ImportBatch batch) {
        return wire("importId", batch.id(), "organizationId", batch.organization(), "format", batch.format(),
                "version", Long.toString(batch.version()), "status", batch.status(), "expiresAt", wireTime(batch.expires()),
                "rowCount", batch.count());
    }

    private ObjectNode parse(String value) {
        try {
            return (ObjectNode) json.readTree(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unreadable service import row", failure);
        }
    }
}
