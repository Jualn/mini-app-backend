package cn.jualn.miniapp.module.person.model.qualification;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public final class MentorQualification {
    private MentorQualification() {}

    public record ProfileWrite(String position,String affiliation,String reason,String verificationReference) {}
    public record QualificationChange(String action,Instant validUntil,String reason,String verificationReference) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Mentor(String personId,String realName,String position,String affiliation,String personStatus,String bindingState,String accountAvailability,String qualificationStatus,String qualificationId,
                         Instant validFrom,Instant validUntil,Instant verifiedAt,String verifiedByUserId,String verificationReference,String version,Instant evaluatedAt,List<String> allowedOperations) {
        public Mentor(String personId,String realName,String position,String affiliation,String personStatus,String bindingState,String accountAvailability,String qualificationStatus,String qualificationId,
                      Instant validFrom,Instant validUntil,Instant verifiedAt,String verifiedByUserId,String verificationReference,String version,Instant evaluatedAt) {
            this(personId,realName,position,affiliation,personStatus,bindingState,accountAvailability,qualificationStatus,qualificationId,validFrom,validUntil,verifiedAt,verifiedByUserId,verificationReference,version,evaluatedAt,null);
        }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CertifiedMentor(String userId,String realName,String position,String affiliation,boolean certified,Instant evaluatedAt,Instant validUntil,String personId,String bindingId,String qualificationId) {}
    public record Answer(String postId,String commentId,Instant createdAt) {}
}
