package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.api.ParticipationAudience;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper.Management;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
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
        try {
            var person = currentPerson(user);
            return person == null ? new ParticipationAudience(null, List.of())
                    : new ParticipationAudience(person, List.copyOf(people.positiveOrganizations(person, people.now())));
        } catch (DataAccessException | ContractProblemException failure) {
            throw unavailable(failure);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean visible(long activity, Long user) {
        try {
            var row = db.management(activity);
            if (row == null || "PUBLIC".equals(row.visibility())) return true;
            var person = currentPerson(user);
            return person != null && withinAudience(row, person);
        } catch (DataAccessException | ContractProblemException failure) {
            // An invalid stored selector is not a client validation error or proof of absence.
            throw unavailable(failure);
        }
    }

    private String currentPerson(Long user) {
        if (user == null || user <= 0) return null;
        var person = people.trustedBoundPerson(user);
        if (person == null) return null;
        if (person.isBlank() || person.length() > 128) throw unavailable(null);
        var lifecycle = people.lifecycle(person);
        if (lifecycle == null) throw unavailable(null);
        if ("ARCHIVED".equals(lifecycle.status())) return null;
        if (!"ACTIVE".equals(lifecycle.status())) throw unavailable(null);
        return person;
    }

    /** Point checks use precise membership evidence; list projections use only positive facts. */
    private boolean withinAudience(Management row, String person) {
        JsonNode config;
        try {
            config = ActivityManagementDocument.parse(json, row.management());
        } catch (IllegalStateException unreadable) {
            throw unavailable(unreadable);
        }
        if (row.visibility() == null || config == null || !config.isObject()
                || (config.has("visibility") && !row.visibility().equals(config.path("visibility").textValue()))) {
            throw unavailable(null);
        }
        String organization = row.organizationId();
        if (organization != null && organization.isBlank()) throw unavailable(null);
        if (config.has("owner")) {
            var owner = config.path("owner");
            boolean consistent = organization == null
                    ? "PLATFORM".equals(owner.path("type").textValue()) && !owner.has("organizationId")
                    : "ORGANIZATION".equals(owner.path("type").textValue())
                        && organization.equals(owner.path("organizationId").textValue());
            if (!consistent) throw unavailable(null);
        }
        if ("PERSONS".equals(row.visibility())) {
            if (config.has("visibleOrganizationId")) throw unavailable(null);
            if (!ActivityManagementDocument.ids(config, "visiblePersonIds", 1000).contains(person)) return false;
        } else if ("ORGANIZATION".equals(row.visibility())) {
            if (config.has("visiblePersonIds")) throw unavailable(null);
            String target = ActivityManagementDocument.id(config, "visibleOrganizationId");
            if (organization != null && !organization.equals(target)) throw unavailable(null);
            organization = target;
        } else {
            throw unavailable(null);
        }
        if (organization == null) return true;
        var fact = people.organizationFact(organization);
        if (fact == null || !organization.equals(fact.organizationId())) throw unavailable(null);
        if ("INACTIVE".equals(fact.status())) return false;
        if (!"ACTIVE".equals(fact.status())) throw unavailable(null);
        return people.cycle(person, organization, people.now()) != null;
    }

    private static ContractProblemException unavailable(Throwable cause) {
        if (cause instanceof ContractProblemException problem && "/problems/service-unavailable".equals(problem.getType())) {
            return problem;
        }
        return ContractProblemException.serviceUnavailable("活动可见范围暂不可用", cause);
    }

    @Override
    @Transactional(readOnly = true)
    public void requireVisible(long activity, Long user) {
        if (!visible(activity, user)) throw ActivityManagementDocument.missing();
    }
}
