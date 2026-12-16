package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.state;

final class ServiceSessionFacts {
    private ServiceSessionFacts() {}

    static Item item(ServiceHoursMapper store, String id, boolean lock) {
        var item = store.item(id, lock);
        if (item == null) throw missing();
        return item;
    }

    static Session session(ServiceHoursMapper store, String id) {
        var session = store.session(id, false);
        if (session == null) throw missing();
        return session;
    }

    static ServiceHoursService.Context locked(ServiceHoursMapper store, ActivityServiceAttendanceAccess activities, String sessionId) {
        var snapshot = session(store, sessionId);
        var initial = item(store, snapshot.itemId(), false);
        if (initial.activityId() != null) activities.lock(initial.activityId());
        var parent = item(store, snapshot.itemId(), true);
        return new ServiceHoursService.Context(parent, store.session(sessionId, true));
    }

    static void active(ActivityServiceAttendanceAccess activities, Item item, Session session) {
        if (!"ACTIVE".equals(item.status()) || (session != null && !"ACTIVE".equals(session.status())))
            throw state("服务事项或场次已经取消");
        if (item.activityId() != null) activities.requireNotCancelled(item.activityId(), true);
    }

}
