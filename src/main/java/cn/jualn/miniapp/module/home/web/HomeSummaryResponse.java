package cn.jualn.miniapp.module.home.web;

import cn.jualn.miniapp.module.home.service.summary.HomeSummary;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Function;

public record HomeSummaryResponse(OffsetDateTime evaluatedAt, Section<Banner> banners,
                                  Section<Article> latestArticles, Section<Activity> upcomingActivities) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Section<T>(HomeSummary.Status status, List<T> items) {}

    public record Cover(String url) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Banner(BannerTargetResponse target, String title, Cover cover) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Article(String id, String title, String summary, OffsetDateTime publishedAt, Cover cover) {}

    public record Stage(String state, OffsetDateTime evaluatedAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Schedule(String kind, OffsetDateTime time, OffsetDateTime startTime, OffsetDateTime endTime) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Activity(String activityId, String title, Stage stage, Schedule schedule, Cover cover) {}

    static HomeSummaryResponse from(HomeSummary summary) {
        return new HomeSummaryResponse(summary.evaluatedAt(),
                section(summary.banners(), item -> new Banner(BannerTargetResponse.from(item.target()),
                        item.title(), cover(item.coverUrl()))),
                section(summary.latestArticles(), item -> new Article(Long.toString(item.id()), item.title(),
                        item.summary(), item.publishedAt(), cover(item.coverUrl()))),
                section(summary.upcomingActivities(), item -> new Activity(Long.toString(item.activityId()),
                        item.title(), new Stage(item.state(), summary.evaluatedAt()), schedule(item), cover(item.coverUrl()))));
    }

    private static <T, R> Section<R> section(HomeSummary.Section<T> part, Function<T, R> convert) {
        return new Section<>(part.status(), part.items() == null ? null : part.items().stream().map(convert).toList());
    }

    private static Cover cover(String url) {
        return url == null ? null : new Cover(url);
    }

    private static Schedule schedule(HomeSummary.Activity activity) {
        return activity.end() == null ? new Schedule("EXACT_POINT", activity.start(), null, null)
                : new Schedule("EXACT_RANGE", null, activity.start(), activity.end());
    }
}
