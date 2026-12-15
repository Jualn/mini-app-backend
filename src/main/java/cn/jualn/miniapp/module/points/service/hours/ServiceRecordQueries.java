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
import static cn.jualn.miniapp.module.points.model.ServiceHoursProtocol.*;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.checkRange;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.category;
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

    public Map<String,Object> recordHistory(long actor, boolean admin, String recordId) {
        var scope = admin ? authorization.read(actor, RECORD_READ) : null;
        String person = admin ? null : authorization.self(actor);
        var row = store.record(recordId);
        if (row == null) throw missing();
        if (admin) scope.require(row.organization());
        else if (!person.equals(row.personId())) throw missing();
        return ServiceRecordHistory.history(store, row);
    }

    public PageResult<Map<String,Object>> records(long actor, boolean admin, String organization, String person, String session,
                                     String category, LocalDate from, LocalDate through, String state,
                                     int limit, String cursor) {
        var filter = recordFilter(actor, admin, organization, person, session, category, from, through, state);
        var page = page("service-records-" + admin, actor, limit, cursor, organization, filter.person(), session,
                category, from, through, state);
        return page.fromWindow(store.records(filter, page.offset(), page.fetch()).stream().map(ServiceHoursService::view).toList());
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
