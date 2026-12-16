package cn.jualn.miniapp.module.home.service.summary;

import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.module.activity.service.query.ActivityQueries;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.article.service.read.ArticleCards;
import cn.jualn.miniapp.module.home.mapper.HomeBannerMapper;
import cn.jualn.miniapp.module.home.mapper.HomeBannerMapper.Row;
import cn.jualn.miniapp.module.home.model.BannerTarget;
import cn.jualn.miniapp.module.home.service.summary.HomeSummary.Activity;
import cn.jualn.miniapp.module.home.service.summary.HomeSummary.Article;
import cn.jualn.miniapp.module.home.service.summary.HomeSummary.Banner;
import cn.jualn.miniapp.module.media.service.delivery.PublicImageReuse;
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
    private final ArticleCards articles;
    private final ArticleInteractions articleInteractions;
    private final ActivityQueries activities;
    private final PublicImageReuse images;

    public List<Banner> banners(boolean display) {
        if (banners.revision() == null) throw AdminQuery.unavailable();
        List<Banner> result = new ArrayList<>();
        for (var row : banners.items()) {
            if (!row.enabled()) continue;
            Banner banner = switch (row.targetType()) {
                case ARTICLE -> {
                    if (display && !articleInteractions.isDisplayVisible(row.targetId())) yield null;
                    var article = articles.publicCard(row.targetId(), false);
                    yield article == null ? null : banner(row, article.title(), article.coverAttachmentId(), !display);
                }
                case ACTIVITY -> {
                    var activity = activities.publicCard(row.targetId(), !display, false);
                    yield activity == null ? null : banner(row, activity.title(), activity.coverAttachmentId(), !display);
                }
            };
            if (banner != null) result.add(banner);
        }
        return List.copyOf(result);
    }

    public List<Article> latestArticles(OffsetDateTime at) {
        return articles.recentPublicCards("PARTY_NEWS", 5).stream()
                .map(card -> new Article(card.id(), card.title(), card.summary(),
                        card.publishedAt().atOffset(at.getOffset()), images.publicUrl(card.coverAttachmentId())))
                .toList();
    }

    public List<Activity> upcomingActivities(OffsetDateTime at, boolean display) {
        return activities.upcomingPublicCards(at.toLocalDateTime(), 2, display).stream()
                .map(row -> new Activity(row.card().id(), row.card().title(), row.state(),
                        row.main().getStartTime().atOffset(at.getOffset()),
                        row.main().getEndTime() == null ? null : row.main().getEndTime().atOffset(at.getOffset()),
                        images.publicUrl(row.card().coverAttachmentId())))
                .toList();
    }

    private Banner banner(Row row, String title, Long targetCover, boolean useOverride) {
        String configured = useOverride && row.coverAttachmentId() != null ? images.reusableUrl(row.coverAttachmentId()) : null;
        return new Banner(new BannerTarget(row.targetType(), row.targetId()),
                !useOverride || row.titleOverride() == null ? title : row.titleOverride(),
                configured == null ? images.publicUrl(targetCover) : configured);
    }
}
