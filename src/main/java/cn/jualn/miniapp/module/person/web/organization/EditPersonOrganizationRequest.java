package cn.jualn.miniapp.module.person.web.organization;

import cn.jualn.miniapp.module.person.service.facts.PersonOrganizations;

import cn.jualn.miniapp.module.person.service.facts.ChangePersonOrganization;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import static cn.jualn.miniapp.module.person.web.PersonRequestJson.*;

public record EditPersonOrganizationRequest(ChangePersonOrganization command) {
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static EditPersonOrganizationRequest parse(JsonNode n) {
        closed(n,"name","description","status","reason","verificationReference","type");var c=new ChangePersonOrganization(optional(n,"name",120),n.has("description")?description(n):null,optional(n,"status",16),string(n,"reason",2000),string(n,"verificationReference",256),optional(n,"type",32));PersonOrganizations.validate(c,false);return new EditPersonOrganizationRequest(c);
    }
}
