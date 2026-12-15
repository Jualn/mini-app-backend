package cn.jualn.miniapp.module.person.web.qualification;

import cn.jualn.miniapp.module.person.model.qualification.MentorQualification;



public final class MentorResponseMapper {
    private MentorResponseMapper() {}
    public static MentorResponses.Mentor mentor(MentorQualification.Mentor b) {return new MentorResponses.Mentor(b.personId(),b.realName(),b.position(),b.affiliation(),b.personStatus(),b.bindingState(),b.accountAvailability(),b.qualificationStatus(),b.qualificationId(),b.validFrom(),b.validUntil(),b.verifiedAt(),b.verifiedByUserId(),b.verificationReference(),b.version(),b.evaluatedAt(),b.allowedOperations());}
    public static MentorResponses.CertifiedMentor certified(MentorQualification.CertifiedMentor b) {return new MentorResponses.CertifiedMentor(b.userId(),b.realName(),b.position(),b.affiliation(),b.certified(),b.evaluatedAt(),b.validUntil(),b.personId(),b.bindingId(),b.qualificationId());}
    public static MentorResponses.Answer answer(MentorQualification.Answer b) {return new MentorResponses.Answer(b.postId(),b.commentId(),b.createdAt());}
}
