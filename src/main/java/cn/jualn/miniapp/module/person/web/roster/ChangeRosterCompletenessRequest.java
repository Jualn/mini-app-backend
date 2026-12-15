package cn.jualn.miniapp.module.person.web.roster;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import static cn.jualn.miniapp.module.person.web.PersonRequestJson.*;

public record ChangeRosterCompletenessRequest(cn.jualn.miniapp.module.person.bo.PersonBO.RosterChange command) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static ChangeRosterCompletenessRequest parse(JsonNode n) {
        closed(n,"action","membershipVersion","reason","verificationReference");
        return new ChangeRosterCompletenessRequest(new cn.jualn.miniapp.module.person.bo.PersonBO.RosterChange(string(n,"action",16),string(n,"membershipVersion",128),string(n,"reason",2000),manualReference(n)));
    }
}
