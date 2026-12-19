package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Separate read composition avoids making the media writer depend back on its subject services. */
@Service
@RequiredArgsConstructor
public class AttachmentReads implements AttachmentReadService {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<cn.jualn.miniapp.module.media.service.delivery.MediaDeliveryUrls> deliveryUrls;
    private final MediaQueries mediaService;
    private final cn.jualn.miniapp.module.media.api.MediaAccess mediaAccess;
    private final ActivityPublicAccess activityService;
    private final PublicEventPublicAccess examService;
    private final cn.jualn.miniapp.module.officialcontent.api.OfficialContentVisibility officialContentVisibility;
    private final cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions articleService;
    private final cn.jualn.miniapp.module.post.service.access.PostPublicAccess posts;

    @Override
    public AttachmentMetadata getPublicAttachment(Long attachmentId) {
        AttachmentMetadata value = mediaService.getAttachment(attachmentId);
        if("CANDIDATE".equals(value.getRetention())) throw ContractProblemException.notFound("附件不存在");
        boolean display = cn.jualn.miniapp.web.PublicDisplay.isAnonymousRead();
        boolean web = cn.jualn.miniapp.common.web.MobileWebRequest.active();
        boolean visible = false;
        for (var target : mediaService.listAttachmentTargets(attachmentId)) {
            if (display) {
                if (Objects.equals(TargetType.ARTICLE.getCode(), target.targetType()))
                    visible = articleService.isDisplayVisible(target.targetId());
                else if (Objects.equals(TargetType.ACTIVITY.getCode(), target.targetType()))
                    visible = activityService.isPubliclyVisible(target.targetId());
                else if (Objects.equals(TargetType.OFFICIAL_CONTENT.getCode(), target.targetType()))
                    visible = officialContentVisibility.isPubliclyVisible(target.targetId());
                if (visible) break;
                continue;
            }
            if(Objects.equals(TargetType.POST.getCode(),target.targetType()) && (!web || posts.isQa(target.targetId()))) visible |= posts.isPubliclyVisible(target.targetId());
            if (Objects.equals(TargetType.ACTIVITY.getCode(), target.targetType())) {
                visible |= activityService.isPubliclyVisible(target.targetId());
            } else if (!web && Objects.equals(TargetType.EXAM.getCode(), target.targetType())) {
                visible |= examService.isPubliclyVisible(target.targetId());
            }
            if (Objects.equals(TargetType.OFFICIAL_CONTENT.getCode(), target.targetType())) {
                visible |= officialContentVisibility.isPubliclyVisible(target.targetId());
            }
            if (Objects.equals(TargetType.ARTICLE.getCode(), target.targetType())) {
                visible |= articleService.isPubliclyVisible(target.targetId());
            }
            if (visible) break;
        }
        if (!visible) {
            throw ContractProblemException.notFound("附件不存在");
        }
        return value;
    }

    @Override
    public AttachmentMetadata getAdminAttachment(Long attachmentId) {
        try {
            mediaAccess.authorizeAdminAttachmentRead(attachmentId,AdminStpUtil.STP_LOGIC.getLoginIdAsLong());
            var value=mediaService.getAttachment(attachmentId);
            if("VIDEO".equals(value.getKind()) || (value.getObjectKey()!=null && value.getObjectKey().startsWith("article/retained/"))) mediaAccess.authorizeArticleMedia();
            if(value.getUrl()!=null && value.getUrl().contains(cn.jualn.miniapp.module.media.service.delivery.MediaDeliveryUrls.PATH))value.setUrl(deliveryUrls.getObject().adminVariant(value.getUrl()));
            return value;
        } catch (ContractProblemException forbidden) {
            if(forbidden.getStatus()==HttpStatus.FORBIDDEN) throw ContractProblemException.notFound("附件不存在");
            throw forbidden;
        }
    }
}
