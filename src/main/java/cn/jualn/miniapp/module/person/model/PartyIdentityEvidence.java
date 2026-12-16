package cn.jualn.miniapp.module.person.model;

import cn.jualn.miniapp.module.person.model.PersonIdentity.IdentityRecord;
import java.time.Instant;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PartyIdentityEvidence(String userId,String identityVerification,String presence,IdentityRecord currentRecord,String effectiveStatus,
                         Instant evaluatedAt,Instant verifiedAt,String verificationMethod,String personId,String bindingId) {}
