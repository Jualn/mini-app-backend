package cn.jualn.miniapp.module.article.service;

import cn.jualn.miniapp.module.article.mapper.MobileArticlePresentationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class MobileArticlePresentation {
    private final ArticleService articles;
    private final MobileArticlePresentationMapper presentation;

    public record Snapshot(int viewOffset, int likeOffset, Map<Long, LocalDateTime> commentTimes) {}

    @Transactional(readOnly = true)
    public Snapshot read(long articleId) {
        articles.assertPublic(articleId);
        var offsets = presentation.offsets(articleId);
        if (offsets == null) {
            return new Snapshot(0, 0, Map.of());
        }
        Map<Long, LocalDateTime> times = new LinkedHashMap<>();
        for (var time : presentation.commentTimes(articleId)) {
            times.put(time.commentId(), time.displayCreatedAt());
        }
        return new Snapshot(offsets.viewOffset(), offsets.likeOffset(), times);
    }
}
