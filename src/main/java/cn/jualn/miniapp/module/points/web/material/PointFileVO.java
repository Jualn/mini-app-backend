package cn.jualn.miniapp.module.points.web.material;

import cn.jualn.miniapp.module.points.web.application.PointsCounterSerializer;
import cn.jualn.miniapp.module.points.web.application.PointsVO;

import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.points.service.hours.ServiceHoursProposals;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.util.List;

public final class PointFileVO {
    private PointFileVO() {}
    public record Credentials(String bucket,String region,List<String> objectKeys,String tmpSecretId,String tmpSecretKey,String sessionToken,
            @JsonSerialize(using=PointsCounterSerializer.class) long expiredTime,String customDomain,String uploadId,String uploadExpiresAt) {
        @Override public String toString() { return "PointFileCredentials[redacted]"; }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record File(String fileId,String ownerUserId,String fileName,String kind,String contentType,int sizeBytes,String createdAt,String applicationId,String unboundExpiresAt) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ProposalFile(String fileId, String ownerUserId, String fileName, String kind, String contentType,
                               int sizeBytes, String createdAt, String unboundExpiresAt, String proposalId,
                               String competitionClaimId) {}

    public static ProposalFile proposalFile(ServiceHoursProposals.ProposalFile result) {
        var file = result.file();
        return new ProposalFile(file.fileId(), Long.toString(file.ownerUserId()), file.fileName(), file.kind(),
                file.contentType(), file.sizeBytes(), wireTime(file.createdAt()), wireTime(file.unboundExpiresAt()),
                result.proposalId(), result.competitionClaimId());
    }

    public record Access(String url,String expiresAt) {
        @Override public String toString() { return "PointFileAccess[redacted]"; }
    }
    public static Credentials credentials(PointMaterial.Credentials c) { return new Credentials(c.bucket(),c.region(),c.objectKeys(),c.tmpSecretId(),c.tmpSecretKey(),c.sessionToken(),c.expiredTime(),c.customDomain(),c.uploadId(),PointsVO.time(c.uploadExpiresAt())); }
    public static File file(PointMaterial.File f) { return new File(f.fileId(),Long.toString(f.ownerUserId()),f.fileName(),f.kind(),f.contentType(),f.sizeBytes(),PointsVO.time(f.createdAt()),PointsVO.id(f.applicationId()),PointsVO.time(f.unboundExpiresAt())); }
    public static Access access(PointMaterial.Access a) { return new Access(a.url(),PointsVO.time(a.expiresAt())); }
}
