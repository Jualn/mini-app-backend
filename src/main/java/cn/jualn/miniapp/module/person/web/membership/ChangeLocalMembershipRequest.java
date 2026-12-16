package cn.jualn.miniapp.module.person.web.membership;

import cn.jualn.miniapp.module.person.model.LocalMembership.LocalMemberChange;
import cn.jualn.miniapp.module.person.model.LocalMembership.LocalMemberKind;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import static cn.jualn.miniapp.module.person.web.PersonRequestJson.*;

public record ChangeLocalMembershipRequest(LocalMemberChange command) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static ChangeLocalMembershipRequest parse(JsonNode n) {
        closed(n,"kind","reason","verificationReference");
        return new ChangeLocalMembershipRequest(new LocalMemberChange(enumeration(n,"kind",LocalMemberKind.class),string(n,"reason",2000),manualReference(n)));
    }
}
