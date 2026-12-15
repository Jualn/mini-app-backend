package cn.jualn.miniapp.module.person.web.identity;

import cn.jualn.miniapp.module.person.web.PersonConverter;

public final class PartyIdentityResponseMapper {
    private PartyIdentityResponseMapper() {}
    public static PartyIdentityResponses.Application application(cn.jualn.miniapp.module.person.model.PartyIdentityApplication b) {return new PartyIdentityResponses.Application(b.applicationId(),b.applicantUserId(),b.status(),b.submittedAt(),b.version(),b.verificationMethod(),b.decidedAt(),b.personId(),b.bindingId());}
    public static PartyIdentityResponses.MyIdentity myIdentity(cn.jualn.miniapp.module.person.model.PartyIdentityEvidence b) {
        var r=b.currentRecord();var record=r==null?null:new cn.jualn.miniapp.module.person.web.PersonVO.IdentityRecord(r.recordId(),r.identityKind(),r.stageId(),r.status(),PersonConverter.time(r.validFrom()),PersonConverter.time(r.validUntil()));
        return new PartyIdentityResponses.MyIdentity(b.userId(),b.identityVerification(),b.presence(),record,b.effectiveStatus(),b.evaluatedAt(),b.verifiedAt(),b.verificationMethod(),b.personId(),b.bindingId());
    }
}
