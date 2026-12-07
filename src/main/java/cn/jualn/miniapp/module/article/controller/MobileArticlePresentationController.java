package cn.jualn.miniapp.module.article.controller;

import cn.jualn.miniapp.module.article.converter.ArticleConverter;
import cn.jualn.miniapp.module.article.service.MobileArticlePresentation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class MobileArticlePresentationController {
    private final MobileArticlePresentation presentation;

    public record Presentation(int viewOffset, int likeOffset, Map<String, String> commentTimes) {}

    @GetMapping("/v1/articles/{articleId}/mobile-presentation")
    public ResponseEntity<Presentation> get(@PathVariable String articleId) {
        var snapshot = presentation.read(ArticleConverter.lookupId(articleId));
        Map<String, String> times = new LinkedHashMap<>();
        snapshot.commentTimes().forEach((id, time) -> times.put(id.toString(), ArticleConverter.time(time)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Presentation(snapshot.viewOffset(), snapshot.likeOffset(), times));
    }
}
