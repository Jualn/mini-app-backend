package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.export.ServiceHoursWorkbook;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.checkRange;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.category;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.matching;

/** Read and export authorized immutable recognition facts. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ServiceRecordQueries {
    private static final Duty[] RECORD_READ = {SERVICE_HOURS_RECOGNIZE, SERVICE_RECORD_CORRECT, SERVICE_RECORD_IMPORT,
            POINTS_HOURS_REPORT};
    private final ServiceHoursMapper store;
    private final ServiceHoursAuthorization authorization;

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record RecordOccurrence(String kind, String date, RecordPeriod period, String sourceOrdinal) {}
    public record RecordPeriod(String from, String through) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record ServiceRecordDetail(String recordId, String itemId, String itemTitle, String sessionId, String personId,
                                      String personDisplayName, String organizationId, String category, RecordOccurrence occurrence,
                                      String source, String state, String version, Integer minutes, String recognizedAt, String ruleVersion) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record RecordRevision(String version, String action, String actorUserId, String actedAt, Integer minutes,
                                 String reason, String proposalId, String importId) {}
    public record RecordHistory(ServiceRecordDetail record, java.util.List<RecordRevision> revisions) {}

    private static ServiceRecordDetail detail(ServiceHoursMapper.Recognition row) {
        var occurrence = row.ordinal() == null ? new RecordOccurrence("DATE", row.from().toString(), null, null)
                : new RecordOccurrence("PERIOD", null, new RecordPeriod(row.from().toString(), row.through().toString()), row.ordinal());
        return new ServiceRecordDetail(row.id(), row.itemId(), row.itemTitle(), row.sessionId(), row.personId(), row.name(),
                row.organization(), row.category(), occurrence, row.source(), row.state(), Long.toString(row.version()),
                row.minutes(), wireTime(row.recognizedAt()), row.ruleVersion());
    }

    public RecordHistory recordHistory(long actor, boolean admin, String recordId) {
        var scope = admin ? authorization.read(actor, RECORD_READ) : null;
        String person = admin ? null : authorization.self(actor);
        var row = store.record(recordId);
        if (row == null) throw missing();
        if (admin) scope.require(row.organization());
        else if (!person.equals(row.personId())) throw missing();
        return new RecordHistory(detail(row), store.revisions(row.id()).stream().map(r ->
                new RecordRevision(Long.toString(r.version()), r.action(), Long.toString(r.actor()), wireTime(r.at()),
                        r.minutes(), r.reason(), r.proposalId(), r.importId())).toList());
    }

    public PageResult<ServiceRecordDetail> records(long actor, boolean admin, String organization, String person, String session,
                                     String category, LocalDate from, LocalDate through, String state,
                                     int limit, String cursor) {
        var filter = recordFilter(actor, admin, organization, person, session, category, from, through, state);
        var page = page("service-records-" + admin, actor, limit, cursor, organization, filter.person(), session,
                category, from, through, state);
        return page.fromWindow(store.records(filter, page.offset(), page.fetch()).stream().map(ServiceRecordQueries::detail).toList());
    }

    public byte[] exportRecords(long actor, String organization, String person, String session, String category,
                                LocalDate from, LocalDate through, String state) {
        if (person == null && session == null) throw invalid("personId");
        checkRange(from, through);
        var filter = new RecordFilter(authorization.read(actor, POINTS_HOURS_REPORT).filter(organization),
                person, session, category(category), from, through, state);
        return ServiceHoursWorkbook.records(store.records(filter, null, null));
    }

    private RecordFilter recordFilter(long actor, boolean admin, String organization, String person, String session,
                                      String category, LocalDate from, LocalDate through, String state) {
        checkRange(from, through);
        if (state != null && !Set.of("EFFECTIVE", "REVOKED").contains(state)) throw invalid("state");
        if (admin && session!=null && category==null) category = ServiceSessionFacts.item(store, ServiceSessionFacts.session(store, session).itemId(), false).category();
        var scopes = admin ? authorization.read(actor, matching(RECORD_READ,category(category))).filter(organization) : null;
        return new RecordFilter(scopes, admin ? person : authorization.self(actor), session,
                category(category), from, through, state);
    }

}
