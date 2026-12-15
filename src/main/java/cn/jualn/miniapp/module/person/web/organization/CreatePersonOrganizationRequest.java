package cn.jualn.miniapp.module.person.web.organization;

import cn.jualn.miniapp.module.person.service.facts.PersonOrganizations;

import cn.jualn.miniapp.module.person.service.facts.ChangePersonOrganization;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import static cn.jualn.miniapp.module.person.web.PersonRequestJson.*;

public record CreatePersonOrganizationRequest(ChangePersonOrganization command) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static CreatePersonOrganizationRequest parse(JsonNode n) {
        closed(n,"name","description","reason","verificationReference","type");var c=new ChangePersonOrganization(string(n,"name",120),description(n),null,string(n,"reason",2000),string(n,"verificationReference",256),string(n,"type",32));PersonOrganizations.validate(c,true);return new CreatePersonOrganizationRequest(c);
    }
}
