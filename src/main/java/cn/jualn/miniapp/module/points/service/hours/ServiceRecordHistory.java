package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;

import java.util.Map;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.view;

final class ServiceRecordHistory {
    private ServiceRecordHistory() {}

    static Map<String,Object> history(ServiceHoursMapper store, Recognition row) {
        return wire("record", view(row), "revisions", store.revisions(row.id()).stream().map(revision ->
                wire("version", Long.toString(revision.version()), "action", revision.action(), "actorUserId",
                        Long.toString(revision.actor()), "actedAt", wireTime(revision.at()), "minutes", revision.minutes(),
                        "reason", revision.reason(), "proposalId", revision.proposalId(), "importId", revision.importId())).toList());
    }

}
