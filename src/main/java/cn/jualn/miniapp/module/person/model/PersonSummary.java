package cn.jualn.miniapp.module.person.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.apache.ibatis.annotations.AutomapConstructor;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PersonSummary(String personId, String realName, String status, Verification identityVerification,
                            Verification membershipVerification, String disambiguation) {
    @AutomapConstructor
    public PersonSummary {}

    public PersonSummary(String personId, String realName, String status, Verification identityVerification,
                         Verification membershipVerification) {
        this(personId, realName, status, identityVerification, membershipVerification, null);
    }
}
