package cn.jualn.miniapp.module.post.service.access;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.post.api.PostCommentAccess;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Post owner 的公开资格；不依赖互动编排，避免 Post → Interact → Post 循环。
 */
@Service
@RequiredArgsConstructor
public class PostPublicAccess {
    public static final long PENDING_VISIBLE_MINUTES = 10;
    private final PostMapper posts;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<GrowthRecordAccess> growth;

    public PostCommentAccess require(Long id, boolean mutation) {
        if (id == null) throw ContractProblemException.badRequest("帖子参数不合法");
        boolean growing=growth.getObject().link(id)!=null;
        Long actor=cn.jualn.miniapp.common.constant.UserContext.getUserId();
        if(growing && mutation){if(actor==null)throw ContractProblemException.notFound("帖子不存在");growth.getObject().guard(actor);}
        Post post = mutation ? posts.lockPost(id) : posts.selectById(id);
        if(post!=null && growing) {
            if(!growth.getObject().readable(post,actor,true)) throw ContractProblemException.notFound("帖子不存在");
            if(mutation && org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive())org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization(){@Override public void beforeCommit(boolean readOnly){if(!growth.getObject().mayRead(id,actor,true))throw ContractProblemException.notFound("帖子不存在");}});
            return new PostCommentAccess(post.getUserId(),post.getPostType());
        }
        if (post == null || !visible(post, LocalDateTime.now(TimeConfig.BUSINESS_ZONE))) {
            throw ContractProblemException.notFound("帖子不存在");
        }
        return new PostCommentAccess(post.getUserId(), post.getPostType());
    }

    /** 点赞历史跳过不可见项，已选定的展示页则必须全部仍可访问。 */
    public record InteractionPage(Set<Long> visibleIds, boolean allCommunity) {
        public InteractionPage {
            visibleIds = Set.copyOf(visibleIds);
        }

        public void requireAll(Collection<Long> ids) {
            if (!visibleIds.containsAll(ids)) throw ContractProblemException.notFound("帖子不存在");
        }
    }

    /** 普通帖子一次读取可见性和真实类型。未命中不能推断为普通帖，须按单项规则核实成长关联和当前成员资格。 */
    public InteractionPage interactionPage(Collection<Long> ids) {
        if (ids.isEmpty()) return new InteractionPage(Set.of(), false);
        var query = new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getPostType, Post::getDeletedAt, Post::getAdminHidden,
                        Post::getStatus, Post::getAuditStatus, Post::getCommunityVersion, Post::getTemporaryVisibleUntil)
                .in(Post::getId, ids);
        excludeGrowth(query);
        var ordinary = new HashMap<Long, Post>();
        posts.selectList(query).forEach(row -> ordinary.put(row.getId(), row));
        var allowed = new HashSet<Long>();
        boolean allCommunity = true;
        for (Long id : ids) {
            Post row = ordinary.get(id);
            String type;
            if (row == null) {
                try {
                    type = require(id, false).postType();
                } catch (ContractProblemException failure) {
                    if (failure.getStatus() == HttpStatus.NOT_FOUND) continue;
                    throw failure;
                }
            } else {
                if (!visible(row, LocalDateTime.now(TimeConfig.BUSINESS_ZONE))) continue;
                type = row.getPostType();
            }
            allowed.add(id);
            allCommunity &= PostType.isCommunityCode(type);
        }
        return new InteractionPage(allowed, allCommunity);
    }

    /** 普通社区帖撤下后仍可撤赞；成长记录不能借底帖类型绕过当前组织资格。 */
    public boolean isCommunityInteraction(long id) {
        if (isGrowth(id)) return PostType.isCommunityCode(require(id, false).postType());
        return isNormal(id);
    }

    public boolean isPubliclyVisible(long id) { var p=posts.selectById(id);return p!=null && growth.getObject().link(id)==null && visible(p,LocalDateTime.now(TimeConfig.BUSINESS_ZONE)); }
    public boolean isNormal(long id) { var p=posts.includingDeleted(id); return p!=null && PostType.isCommunityCode(p.getPostType()); }
    public boolean isQa(long id) {var p=posts.includingDeleted(id);return p!=null && "MENTOR_QA".equals(p.getPostType());}
    public boolean isGrowth(long id){return growth.getObject().link(id)!=null;}
    public String questionVersion(long id) {var p=posts.selectById(id);return p==null?null:p.getQuestionVersion();}
    public void lockForTransition(long id) { posts.lockPost(id); }
    public static boolean visible(Post post, LocalDateTime now) {
        if (post.getDeletedAt()!=null || Boolean.TRUE.equals(post.getAdminHidden()) || !Integer.valueOf(2).equals(post.getStatus())) return false;
        if (Integer.valueOf(1).equals(post.getAuditStatus())) return true;
        return Integer.valueOf(0).equals(post.getAuditStatus()) && Boolean.TRUE.equals(post.getCommunityVersion())
                && post.getTemporaryVisibleUntil()!=null && now.isBefore(post.getTemporaryVisibleUntil());
    }
    public static void publicAuditCondition(LambdaQueryWrapper<Post> query) {
        excludeGrowth(query);
        LocalDateTime now=LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        query.eq(Post::getAdminHidden,false).and(w -> w.eq(Post::getAuditStatus,1)
                .or(p -> p.eq(Post::getAuditStatus,0).eq(Post::getCommunityVersion,true).gt(Post::getTemporaryVisibleUntil,now)));
    }
    public static void excludeGrowth(LambdaQueryWrapper<Post> query) {query.apply("NOT EXISTS (SELECT 1 FROM post_growth_record growth WHERE growth.post_id=post.id)");}
}
