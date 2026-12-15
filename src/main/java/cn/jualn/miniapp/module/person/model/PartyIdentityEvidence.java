package cn.jualn.miniapp.module.person.model;

import java.time.Instant;
import cn.jualn.miniapp.module.person.bo.PersonBO;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PartyIdentityEvidence(String userId,String identityVerification,String presence,PersonBO.IdentityRecord currentRecord,String effectiveStatus,
                         Instant evaluatedAt,Instant verifiedAt,String verificationMethod,String personId,String bindingId) {}
