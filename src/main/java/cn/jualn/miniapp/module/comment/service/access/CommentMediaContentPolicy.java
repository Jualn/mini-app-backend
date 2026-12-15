package cn.jualn.miniapp.module.comment.service.access;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.audit.service.review.ContentSafetyAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.media.api.MediaContentPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service @RequiredArgsConstructor
public class CommentMediaContentPolicy implements MediaContentPolicy {
    private final CommunityCommentMapper comments;
    private final CommentTargetAccess targets;
    private final CurrentAuthorization authorization;
    public TargetType targetType(){return TargetType.COMMENT;}
    public boolean mayRead(long id,String key,Long actor) {
        var c=comments.get(id);
        if(c==null || !key.equals(c.getImageObjectKey()) || c.getDeletedAt()!=null || c.getStatus()==3)return false;
        if(cn.jualn.miniapp.common.web.MobileWebRequest.active() && !targets.isQaPostComment(id)) return false;
        if(actor!=null && actor.equals(c.getUserId())) {
            try {targets.requireSubject(TargetType.fromCode(c.getTargetType()),c.getTargetId(),false);return true;}
            catch(cn.jualn.miniapp.common.exception.ContractProblemException missing){return false;}
        }
        try {targets.requirePublic(id,false);return true;}
        catch(cn.jualn.miniapp.common.exception.ContractProblemException missing){return false;}
    }
    public boolean mayReadAdmin(long id,String key,long operator) {
        var c=comments.get(id);if(c==null || !key.equals(c.getImageObjectKey()))return false;
        if(c.getTargetType()==1 && growth.link(c.getTargetId())!=null)return growth.allowedAdmin(c.getTargetId(),operator,"POST_MODERATE","content:read") || growth.allowedAdmin(c.getTargetId(),operator,"POST_SAFETY_REVIEW","review:read") || growth.allowedAdmin(c.getTargetId(),operator,"REPORT_HANDLE","report:read");
        String space=CommentTargetAccess.namespace(c.getTargetType());var d=authorization.current(operator);
        return d.allows("content:read",space) || d.allowsWork(ContentSafetyAuthorization.duty(space),space,"review:read");
    }
    @org.springframework.beans.factory.annotation.Autowired private cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess growth;
}
