package cn.jualn.miniapp.module.learningtask.web.publication;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.learningtask.model.AudiencePreview;
import cn.jualn.miniapp.module.learningtask.model.PreviewMember;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

@Component
public class LearningPublicationConverter {
    public AudiencePreviewResponse preview(AudiencePreview p) {
        return preview(p, null);
    }

    public AudiencePreviewResponse preview(AudiencePreview p, PreviewMembersResponse firstPage) {
        return new AudiencePreviewResponse(id(p.previewId()),id(p.taskId()),p.purpose().name(),p.members().size(),
                p.newAssignmentCount(),p.alreadyAssignedCount(),time(p.expiresAt()),time(p.createdAt()),p.canApply(),p.blockedCount(),p.restoringAssignmentCount(),firstPage);
    }

    public PreviewMemberResponse audienceMember(PreviewMember member, LearningTaskRecipientOptions.Display recipientDisplay) {
        return new PreviewMemberResponse(member.subject(), member.availability(), nullable(member.deliveryUserId()),
                member.bindingId(), member.alreadyAssigned(), recipientDisplay);
    }

    public String time(LocalDateTime value) { return value==null?null:value.atZone(TimeConfig.BUSINESS_ZONE).format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME); }
    private String id(long value) { return Long.toString(value); }
    private String nullable(Long value) { return value==null?null:value.toString(); }
}
