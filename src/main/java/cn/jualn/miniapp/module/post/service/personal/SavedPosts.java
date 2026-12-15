package cn.jualn.miniapp.module.post.service.personal;

import cn.jualn.miniapp.module.post.service.community.CommunityPost.*;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostCommunityMapper;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.PostDetail;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.community.PostLifecycle;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static cn.jualn.miniapp.module.post.service.community.CommunitySubmissions.*;

/** Personal relations and opening history; Interact still owns daily view deduplication. */
@Service
@RequiredArgsConstructor
public class SavedPosts {
    private final PostMapper posts;
    private final PostCommunityMapper community;
    private final PostPublicAccess access;
    private final PlatformTransactionManager transactions;
    private final org.springframework.beans.factory.ObjectProvider<GrowthRecordAccess> growth;
    private final PersonalPostDetails personalPosts;

    public record FavoriteState(Long postId, boolean favorited) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Saved(Long postId, String availability, PostDetail post,
            OffsetDateTime favoritedAt, OffsetDateTime lastViewedAt, OffsetDateTime expiresAt) { }

    public FavoriteState favorite(long post, Boolean value) {
        long actor = actor();
        var transaction=new TransactionTemplate(transactions);transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction.execute(tx -> {
            if(growth.getObject().link(post)!=null)access.require(post,true);
            if (!Boolean.FALSE.equals(value)) normal(post, true);
            if (Boolean.TRUE.equals(value)) community.favorite(actor,post);
            else if (Boolean.FALSE.equals(value)) community.unfavorite(actor,post);
            return new FavoriteState(post,community.favorited(actor,post));
        });
    }
    public Page<Saved> saved(boolean history,String cursor,int size) {return saved(history,cursor,size,"NORMAL");}
    public Page<Saved> saved(boolean history, String cursor, int size,String postType) {
        typeFilter(postType);
        size(size); long actor = actor(); String context = (history ? "history/" : "favorites/") + actor+"/"+postType;
        String pos = QueryBoundCursor.decode(cursor,context); LocalDateTime time = null; Long id = null;
        if (pos != null) try { var parts=pos.split("\\|",-1); if(parts.length!=2) throw new IllegalArgumentException(); time=LocalDateTime.parse(parts[0]); id=Long.valueOf(parts[1]); if(id<1) throw new IllegalArgumentException(); }
        catch(IllegalArgumentException failure) { throw QueryBoundCursor.invalid(); }
        var rows = history ? community.views(actor,now().minusDays(90),time,id,size+1,postType) : community.favorites(actor,time,id,size+1,postType);
        boolean more=rows.size()>size; var page=more?rows.subList(0,size):rows;
        return new Page<>(page.stream().map(r -> saved(r,history)).toList(),more,
                more?QueryBoundCursor.encode(page.get(page.size()-1).time()+"|"+page.get(page.size()-1).postId(),context):null);
    }
    private Saved saved(PostCommunityMapper.SavedRow r,boolean history) {
        Post p=posts.selectById(r.postId());
        boolean visible=p!=null && !"PRIVATE".equals(PostLifecycle.current(p,now()).visibility());
        return new Saved(r.postId(),visible?"AVAILABLE":"UNAVAILABLE",visible?personalPosts.representation(p):null,
                history?null:offset(r.time()),history?offset(r.time()):null,history?offset(r.time().plusDays(90)):null);
    }
    public OffsetDateTime clearHistory() { return new TransactionTemplate(transactions).execute(tx -> { long actor=actor();  community.clearViews(actor); return offset(now()); }); }
    @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public boolean recordOpening(long actor,long post) {
        var p=posts.lockPost(post);
        if(p==null || !PostType.isCommunityCode(p.getPostType())) return false;
        access.require(post,true);
        community.viewed(actor,post,now());
        return true;
    }
    @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void countOpening(long post) { posts.incrementViewCount(post,1L); }
    private void normal(long post,boolean lock) { if(!PostType.isCommunityCode(access.require(post,lock).postType())) throw ContractProblemException.notFound("帖子不存在"); }
}
