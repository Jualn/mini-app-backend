package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.model.roster.RosterCompleteness.RosterChange;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import static cn.jualn.miniapp.module.person.web.PersonRequestJson.*;

public record ChangeRosterCompletenessRequest(RosterChange command) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static ChangeRosterCompletenessRequest parse(JsonNode n) {
        closed(n,"action","membershipVersion","reason","verificationReference");
        return new ChangeRosterCompletenessRequest(new RosterChange(string(n,"action",16),string(n,"membershipVersion",128),string(n,"reason",2000),manualReference(n)));
    }
}
