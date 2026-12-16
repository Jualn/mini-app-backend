package cn.jualn.miniapp.module.person.web.access;

import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Reason;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import static cn.jualn.miniapp.module.person.web.PersonRequestJson.*;

public record RevokePersonScopeRequest(Reason command) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static RevokePersonScopeRequest parse(JsonNode n) {
        closed(n,"reason","verificationReference");return new RevokePersonScopeRequest(new Reason(string(n,"reason",2000),string(n,"verificationReference",256)));
    }
}
