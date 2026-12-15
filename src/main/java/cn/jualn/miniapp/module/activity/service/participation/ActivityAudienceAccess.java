package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.activity.model.ParticipationAudience;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
class ActivityAudienceAccess implements ActivityVisibility {
    private final ActivityParticipationMapper db;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    @Override
    @Transactional(readOnly = true)
    public ParticipationAudience audience(Long user) {
        if (user == null || user <= 0) return new ParticipationAudience(null,List.of());
        var person = people.trustedBoundPerson(user);
        return person == null ? new ParticipationAudience(null,List.of())
                : new ParticipationAudience(person,List.copyOf(people.positiveOrganizations(person,people.now())));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean visible(long activity, Long user) {
        var row = db.management(activity);
        if (row == null || "PUBLIC".equals(row.visibility())) return true;
        if (user == null || user<=0) return false;
        var person = people.trustedBoundPerson(user);
        if (person == null) return false;
        var config = ActivityManagementDocument.parse(json, row.management());
        if (row.organizationId()!=null && people.cycle(person,row.organizationId(),people.now())==null) return false;
        if ("ORGANIZATION".equals(row.visibility()))
            return people.cycle(person,ActivityManagementDocument.id(config,"visibleOrganizationId"),people.now())!=null;
        return "PERSONS".equals(row.visibility()) && ActivityManagementDocument.ids(config,"visiblePersonIds",1000).contains(person);
    }

    @Override
    @Transactional(readOnly = true)
    public void requireVisible(long activity, Long user) {
        if (!visible(activity,user)) throw ActivityManagementDocument.missing();
    }

}
