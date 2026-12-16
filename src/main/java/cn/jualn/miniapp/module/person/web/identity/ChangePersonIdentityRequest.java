package cn.jualn.miniapp.module.person.web.identity;

import cn.jualn.miniapp.module.person.model.PersonIdentity.ChangeKind;
import cn.jualn.miniapp.module.person.model.PersonIdentity.IdentityChange;
import cn.jualn.miniapp.module.person.service.facts.PersonIdentityFacts;


import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

import static cn.jualn.miniapp.module.person.PersonProblems.invalid;

import static cn.jualn.miniapp.module.person.web.PersonRequestJson.*;

public record ChangePersonIdentityRequest(IdentityChange command) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static ChangePersonIdentityRequest parse(JsonNode n) {
        closed(n,"kind","stageId","validUntil","correctsChangeId","reason","verificationReference");
        var kind=enumeration(n,"kind",ChangeKind.class);var stage=optional(n,"stageId",64);
        if(stage!=null && !Set.of("PARTY_ACTIVIST","PARTY_DEVELOPMENT_CANDIDATE","PROBATIONARY_PARTY_MEMBER","FULL_PARTY_MEMBER").contains(stage)) throw invalid("stageId");
        var command=new IdentityChange(kind,stage,time(n,"validUntil"),optional(n,"correctsChangeId",128),string(n,"reason",2000),manualReference(n));
        PersonIdentityFacts.validate(command);return new ChangePersonIdentityRequest(command);
    }
}
