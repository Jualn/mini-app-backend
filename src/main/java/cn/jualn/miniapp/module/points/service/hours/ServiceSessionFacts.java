package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import java.time.LocalDateTime;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.shanghaiDate;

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

    static ActivityServiceAttendanceAccess.RecognitionWindow volunteerWindow(ActivityServiceAttendanceAccess access, Item item, LocalDateTime now) {
        return item.activityId() == null ? null : access.recognitionWindow(item.activityId(), now);
    }

    /** Same per-session gate for reads and writes. Date-only independent sessions finish at day end. */
    static boolean volunteerEnded(Item item, Session session, ActivityServiceAttendanceAccess.RecognitionWindow activity, LocalDateTime now) {
        if (!"ACTIVE".equals(item.status()) || !"ACTIVE".equals(session.status()) || shanghaiDate(now).isBefore(session.through())) return false;
        if (item.activityId() != null && (activity == null || !activity.available() || !activity.started())) return false;
        if (session.ends() != null) return !now.isBefore(session.recognitionAvailableAt());
        if ("CHECK_IN_OUT".equals(session.mode())) return false;
        return shanghaiDate(now).isAfter(session.through()) || activity != null && activity.ended();
    }

    static void active(ActivityServiceAttendanceAccess activities, Item item, Session session) {
        if (!"ACTIVE".equals(item.status()) || (session != null && !"ACTIVE".equals(session.status())))
            throw state("服务事项或场次已经取消");
        if (item.activityId() != null) activities.requireNotCancelled(item.activityId(), true);
    }

}
