package cn.jualn.miniapp.module.interact.service;

import cn.jualn.miniapp.module.interact.service.access.InteractionAccess;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikes;
import cn.jualn.miniapp.module.interact.service.like.LikeCache;
import cn.jualn.miniapp.module.interact.service.like.LikeNotifications;
import cn.jualn.miniapp.module.interact.service.share.InteractionShares;
import cn.jualn.miniapp.module.interact.service.view.InteractionViews;

import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess;
import cn.jualn.miniapp.module.comment.service.article.ArticleCommentNotifications;
import cn.jualn.miniapp.module.comment.api.CommentNotificationFactsService;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.interact.mapper.ViewLogMapper;
import cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.post.api.PostNotificationFactsService;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.infrastructure.cache.RedisPendingDeltas;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.interact.mapper.LikeRecordMapper;
import cn.jualn.miniapp.module.interact.mapper.ShareRecordMapper;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;

/** Test fixture wiring; assertions use individual production capabilities, never an aggregate facade. */
public class InteractionTestServices {
    private final InteractionLikes likes;
    private final InteractionLikeQueries likeQueries;
    private final InteractionCounts counts;
    private final InteractionShares shares;
    private final InteractionViews views;
    private final PostPublicAccess publicPosts = org.mockito.Mockito.mock(PostPublicAccess.class);
    private final PublicEventPublicAccess events = org.mockito.Mockito.mock(PublicEventPublicAccess.class);

    public InteractionTestServices(LikeRecordMapper likeRecordMapper,
            ShareRecordMapper shareRecordMapper,
            RedisService redisService,
            InteractionSubjects subjects,
            PostNotificationFactsService postNotificationFacts,
            CommentNotificationFactsService commentNotificationFacts,
            PublicProfiles userService,
            UserAccountService userAccounts,
            NotifyService notifyService,
            ArticleInteractions articleService,
            CommentTargetAccess commentTargetAccess,
            ViewLogMapper viewLogMapper,
            ArticleCommentNotifications articleCommentNotifications) {
        var access = new InteractionAccess(userAccounts, publicPosts, org.mockito.Mockito.mock(ActivityPublicAccess.class),
                events, articleService, commentTargetAccess);
        org.mockito.Mockito.lenient().when(publicPosts.require(org.mockito.ArgumentMatchers.anyLong(),org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(new cn.jualn.miniapp.module.post.api.PostCommentAccess(8L,"GROWTH"));
        var notifications = new LikeNotifications(postNotificationFacts, commentNotificationFacts, userService, notifyService, articleService, commentTargetAccess, articleCommentNotifications, publicPosts);
        var cache = new LikeCache(redisService);
        likes = new InteractionLikes(likeRecordMapper, articleService, access, notifications, cache);
        likeQueries = new InteractionLikeQueries(likeRecordMapper, access);
        counts = new InteractionCounts(likeRecordMapper, shareRecordMapper, redisService, subjects, articleService, access);
        shares = new InteractionShares(shareRecordMapper, articleService, access, org.mockito.Mockito.mock(cn.jualn.miniapp.module.interact.mapper.PostInteractionMapper.class));
        views = new InteractionViews(org.mockito.Mockito.mock(RedisPendingDeltas.class), articleService, viewLogMapper, access, org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.personal.SavedPosts.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.interact.mapper.PostInteractionMapper.class));
    }

    public InteractionLikes likes() { return likes; }

    public InteractionLikeQueries likeQueries() { return likeQueries; }

    public InteractionCounts counts() { return counts; }

    public InteractionShares shares() { return shares; }

    public InteractionViews views() { return views; }

    public PostPublicAccess posts() { return publicPosts; }

    PublicEventPublicAccess events() { return events; }
}
