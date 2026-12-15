package cn.jualn.miniapp.module.article.web;

import cn.jualn.miniapp.module.article.service.favorite.ArticleFavorites;
import cn.jualn.miniapp.module.article.web.ArticleRepresentations.Summary;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor
public class ArticleFavoriteController {
 private final ArticleFavorites service;private final ArticleConverter converter;
 @JsonInclude(JsonInclude.Include.NON_NULL) public record Item(String articleId,String favoritedAt,String availability,Summary article) {}
 @JsonInclude(JsonInclude.Include.NON_NULL) public record Page(List<Item> items,String nextCursor) {}
 public record FavoriteResponse(String articleId, boolean favorited) {
  static FavoriteResponse from(ArticleFavorites.State state) {
   return new FavoriteResponse(state.articleId(), state.favorited());
  }
 }
 @GetMapping("/v1/articles/{articleId}/favorite") public ResponseEntity<FavoriteResponse> get(@PathVariable String articleId) {return response(FavoriteResponse.from(service.get(ArticleConverter.lookupId(articleId))));}
 @PutMapping("/v1/articles/{articleId}/favorite") public ResponseEntity<FavoriteResponse> set(@PathVariable String articleId) {return response(FavoriteResponse.from(service.set(ArticleConverter.lookupId(articleId))));}
 @DeleteMapping("/v1/articles/{articleId}/favorite") public ResponseEntity<FavoriteResponse> remove(@PathVariable String articleId) {service.remove(ArticleConverter.lookupId(articleId));return response(new FavoriteResponse(articleId,false));}
 @GetMapping("/v1/users/me/article-favorites") public ResponseEntity<Page> list(@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int pageSize) {
  var page=service.list(cursor,pageSize);
  return response(new Page(page.items().stream().map(i->new Item(Long.toString(i.articleId()),ArticleConverter.time(i.favoritedAt()),i.article()==null?"UNAVAILABLE":"AVAILABLE",i.article()==null?null:converter.summary(i.article()))).toList(),page.nextCursor()));
 }
 private <T> ResponseEntity<T> response(T value) {return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);}
}
