package cn.jualn.miniapp.module.post.service.governance;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.post.api.CommunityLifecycle;
import cn.jualn.miniapp.module.post.api.PostManagementRecord;
import cn.jualn.miniapp.module.post.mapper.PostCommunityMapper;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.author.PostEditingService;
import cn.jualn.miniapp.module.post.service.community.PostLifecycle;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service @RequiredArgsConstructor
public class PostManagementQueries {
    private final PostMapper posts;
    private final PostCommunityMapper community;
    private final org.springframework.beans.factory.ObjectProvider<PostEditingService> editing;
    private final CurrentAuthorization authorization;
    private final Clock clock;
    public record State(CommunityLifecycle lifecycle,List<PostManagementRecord> history,String editableEtag,boolean restorable,boolean curatable) { }
    /** Called only by the report owner after authorizing an existing case for this exact target. */
    public State reportEvidence(long id) {
        var p=posts.includingDeleted(id);
        if(p==null || !PostType.isCommunityCode(p.getPostType()))return null;
        return new State(PostLifecycle.current(p,PlatformTime.businessNow(clock)),community.historyFor(id),null,false,false);
    }
    public State get(long id,long actor) {
        var p=posts.includingDeleted(id);if(p==null || !PostType.isCommunityCode(p.getPostType()))return null;
        authorization.require(actor, "POST","content:read");
        var life=PostLifecycle.current(p,PlatformTime.businessNow(clock));
        var history=community.historyFor(id);
        var decision=authorization.current(actor);
        boolean curate=decision.allowsAll("POST","content:read","post:curate");
        boolean dispose=decision.allowsAll("POST","content:read","post:dispose");
        return new State(life,history,curate && p.getDeletedAt()==null?editing.getObject().version(p).etag():null,
                dispose && p.getDeletedAt()==null && Boolean.TRUE.equals(p.getAdminHidden()) && p.getAuditStatus()==1 && p.getStatus()==2 && history.stream().anyMatch(h->"TAKE_DOWN".equals(h.action())),curate && p.getDeletedAt()==null && !Boolean.TRUE.equals(p.getAdminHidden()));
    }
}
