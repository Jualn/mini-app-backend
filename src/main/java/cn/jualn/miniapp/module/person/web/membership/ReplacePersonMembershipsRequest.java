package cn.jualn.miniapp.module.person.web.membership;

import cn.jualn.miniapp.module.person.model.PersonMemberships.MemberInput;
import cn.jualn.miniapp.module.person.model.PersonMemberships.MembershipChange;
import cn.jualn.miniapp.module.person.model.Verification;
import cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts;


import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

import static cn.jualn.miniapp.module.person.PersonProblems.invalid;

import static cn.jualn.miniapp.module.person.web.PersonRequestJson.*;

public record ReplacePersonMembershipsRequest(MembershipChange command) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static ReplacePersonMembershipsRequest parse(JsonNode n) {
        closed(n,"verification","memberships","reason","verificationReference");List<MemberInput> members=null;
        if(n.has("memberships")) {
            var items=n.get("memberships");if(!items.isArray() || items.size()>100) throw invalid("memberships");members=new ArrayList<>();
            for(var item:items) { closed(item,"organizationId","validUntil");members.add(new MemberInput(string(item,"organizationId",128),time(item,"validUntil"))); }
        }
        var command=new MembershipChange(enumeration(n,"verification",Verification.class),members,string(n,"reason",2000),manualReference(n));PersonMembershipFacts.validate(command);return new ReplacePersonMembershipsRequest(command);
    }
}
