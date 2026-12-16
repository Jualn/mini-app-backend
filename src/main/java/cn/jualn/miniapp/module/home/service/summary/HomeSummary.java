package cn.jualn.miniapp.module.home.service.summary;

import cn.jualn.miniapp.module.home.model.BannerTarget;

import java.time.OffsetDateTime;
import java.util.List;

/** All sections share one evaluation time, but have independent availability. */
public record HomeSummary(OffsetDateTime evaluatedAt, Section<Banner> banners,
                          Section<Article> latestArticles, Section<Activity> upcomingActivities) {
    public record Banner(BannerTarget target, String title, String coverUrl) {}
    public record Article(long id, String title, String summary, OffsetDateTime publishedAt, String coverUrl) {}
    public record Activity(long activityId, String title, String state, OffsetDateTime start, OffsetDateTime end,
                           String coverUrl) {}

    public enum Status { READY, EMPTY, UNAVAILABLE }

    public record Section<T>(Status status, List<T> items) {
        static <T> Section<T> of(List<T> items) {
            return new Section<>(items.isEmpty() ? Status.EMPTY : Status.READY, items);
        }

        static <T> Section<T> unavailable() {
            return new Section<>(Status.UNAVAILABLE, null);
        }
    }
}
