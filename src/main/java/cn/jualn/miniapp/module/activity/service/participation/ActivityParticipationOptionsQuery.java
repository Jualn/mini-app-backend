package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.module.activity.api.ActivityParticipationOptions;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class ActivityParticipationOptionsQuery implements ActivityParticipationOptions {
    private final ActivityParticipationMapper activities;

    @Override
    public Participation participation(long activityId) {
        var row = activities.management(activityId);
        return row == null ? null : new Participation(row.organizationId(), row.itemId());
    }

    @Override
    public List<Registration> registrationCandidates(long activityId, String keyword, Long after, int limit) {
        return activities.registrationCandidates(activityId, keyword, after, limit).stream()
                .map(row -> new Registration(row.id(), row.userId(), row.personId(), row.displayName()))
                .toList();
    }
}
