package cn.jualn.miniapp.module.activity.api;

import java.util.List;

/** Current Activity facts used to build participation options. This API does not grant access. */
public interface ActivityParticipationOptions {
    Participation participation(long activityId);

    List<Registration> registrations(long activityId);

    record Participation(String organizationId, String itemId) {}

    record Registration(long id, long userId) {}
}
