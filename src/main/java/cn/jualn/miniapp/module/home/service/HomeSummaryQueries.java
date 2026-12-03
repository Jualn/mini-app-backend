package cn.jualn.miniapp.module.home.service;

import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.module.activity.service.ActivityQueries;
import cn.jualn.miniapp.module.article.service.ArticleService;
import cn.jualn.miniapp.module.home.mapper.HomeBannerMapper;
import cn.jualn.miniapp.module.home.mapper.HomeBannerMapper.Row;
import cn.jualn.miniapp.module.home.model.HomeContent.*;
import cn.jualn.miniapp.module.media.service.PublicImageReuse;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.web.PublicDisplay;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 2)
public class HomeSummaryQueries {
    private final HomeBannerMapper banners;
    private final ArticleService articles;
    private final ActivityQueries activities;
    private final PublicImageReuse images;

    public List<Banner> banners() {
        return banners(null);
    }

    public List<Banner> banners(PublicDisplay.Scope display) {
        if (banners.revision() == null) throw AdminQuery.unavailable();
        List<Banner> result = new ArrayList<>();
        for (var row : banners.items()) {
            if (!row.enabled()) continue;
            Banner banner = switch (row.targetType()) {
                case ARTICLE -> {
                    if (display != null && !articles.isDisplayVisible(row.targetId(), display.articleIds())) yield null;
                    var article = articles.publicCard(row.targetId(), false);
                    yield article == null ? null : banner(row, article.title(), article.coverAttachmentId(), display == null);
                }
                case ACTIVITY -> {
                    if (display != null && !display.activityIds().contains(row.targetId())) yield null;
                    var activity = activities.publicCard(row.targetId(), display == null, false);
                    yield activity == null ? null : banner(row, activity.title(), activity.coverAttachmentId(), display == null);
                }
            };
            if (banner != null) result.add(banner);
        }
        return List.copyOf(result);
    }

    public List<Article> latestArticles(OffsetDateTime at) {
        return latestArticles(at, null);
    }

    public List<Article> latestArticles(OffsetDateTime at, PublicDisplay.Scope display) {
        var cards = display == null ? articles.recentPublicCards("PARTY_NEWS", 5)
                : articles.recentPublicCards("PARTY_NEWS", 5, display.articleIds());
        return cards.stream()
                .map(card -> new Article(Long.toString(card.id()), card.title(), card.summary(),
                        card.publishedAt().atOffset(at.getOffset()), cover(images.publicUrl(card.coverAttachmentId()))))
                .toList();
    }

    public List<Activity> upcomingActivities(OffsetDateTime at) {
        return upcomingActivities(at, null);
    }

    public List<Activity> upcomingActivities(OffsetDateTime at, PublicDisplay.Scope display) {
        var cards = display == null ? activities.upcomingPublicCards(at.toLocalDateTime(), 2)
                : activities.upcomingPublicCards(at.toLocalDateTime(), 2, display.activityIds());
        return cards.stream()
                .map(row -> new Activity(Long.toString(row.card().id()), row.card().title(), new Stage(row.state(), at),
                        schedule(row.main(), at), cover(images.publicUrl(row.card().coverAttachmentId()))))
                .toList();
    }

    private Banner banner(Row row, String title, Long targetCover, boolean useOverride) {
        String configured = useOverride && row.coverAttachmentId() != null ? images.reusableUrl(row.coverAttachmentId()) : null;
        return new Banner(HomeBannerService.target(row.targetType(), row.targetId()), !useOverride || row.titleOverride() == null ? title : row.titleOverride(),
                cover(configured == null ? images.publicUrl(targetCover) : configured));
    }

    private static Schedule schedule(TimelineFactBO node, OffsetDateTime evaluatedAt) {
        var start = node.getStartTime().atOffset(evaluatedAt.getOffset());
        return node.getEndTime() == null ? new Schedule("EXACT_POINT", start, null, null)
                : new Schedule("EXACT_RANGE", null, start, node.getEndTime().atOffset(evaluatedAt.getOffset()));
    }

    private static Cover cover(String url) {
        return url == null ? null : new Cover(url);
    }
}
