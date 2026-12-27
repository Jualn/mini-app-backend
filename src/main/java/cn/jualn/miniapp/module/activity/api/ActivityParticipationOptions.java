package cn.jualn.miniapp.module.activity.api;

import java.util.List;

/** Current Activity facts used to build participation options. This API does not grant access. */
public interface ActivityParticipationOptions {
    Participation participation(long activityId);

    List<Registration> registrationCandidates(long activityId, String keyword, Long after, int limit);

    record Participation(String organizationId, String itemId) {}

    record Registration(long id, long userId, String personId, String displayName) {}
}
