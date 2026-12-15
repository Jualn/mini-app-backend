package cn.jualn.miniapp.module.person.web.identity;

import cn.jualn.miniapp.module.person.web.PersonVO;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

public final class PartyIdentityResponses {
    private PartyIdentityResponses() {}
    public record Application(String applicationId,String applicantUserId,String status,Instant submittedAt,String version,String verificationMethod,Instant decidedAt,String personId,String bindingId) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MyIdentity(String userId,String identityVerification,String presence,PersonVO.IdentityRecord currentRecord,String effectiveStatus,Instant evaluatedAt,Instant verifiedAt,String verificationMethod,String personId,String bindingId) {}
}
