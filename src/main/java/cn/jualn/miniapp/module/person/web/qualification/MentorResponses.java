package cn.jualn.miniapp.module.person.web.qualification;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public final class MentorResponses {
    private MentorResponses() {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Mentor(String personId,String realName,String position,String affiliation,String personStatus,String bindingState,String accountAvailability,String qualificationStatus,String qualificationId,Instant validFrom,Instant validUntil,Instant verifiedAt,String verifiedByUserId,String verificationReference,String version,Instant evaluatedAt,List<String> allowedOperations) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CertifiedMentor(String userId,String realName,String position,String affiliation,boolean certified,Instant evaluatedAt,Instant validUntil,String personId,String bindingId,String qualificationId) {}
    public record Answer(String postId,String commentId,Instant createdAt) {}
}
