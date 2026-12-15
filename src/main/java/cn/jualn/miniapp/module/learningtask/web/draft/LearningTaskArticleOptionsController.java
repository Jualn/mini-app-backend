package cn.jualn.miniapp.module.learningtask.web.draft;

import cn.jualn.miniapp.common.time.PlatformTime;

import cn.jualn.miniapp.common.web.ResourceLookupIds;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskArticleOptions;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController @RequiredArgsConstructor
public class LearningTaskArticleOptionsController {
 private final LearningTaskArticleOptions options;
 public record Publisher(String id,String displayName) {}
 @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
 public record Item(String articleId,String title,String publishedAt,String publisherNameSnapshot,Publisher publisher,String categoryId) {}
 @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
 public record Category(String id,String displayName,String parentId) {}
 @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
 public record Page(java.util.List<Item> items,String nextCursor,java.util.List<Category> categoryOptions) {}
 @GetMapping("/v1/admin/learning-task-article-options")
 public ResponseEntity<Page> list(@RequestParam(required=false) String taskId,@RequestParam(required=false) String targetType,@RequestParam(required=false) String organizationId,
    @RequestParam(required=false) String q,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int pageSize,@RequestParam(required=false) String categoryId,@RequestParam(defaultValue="-publishedAt") String sort) {
  var value=options.list(ResourceLookupIds.optionalQuery(taskId),targetType,organizationId,q,cursor,pageSize,ResourceLookupIds.optionalQuery(categoryId),sort);
  return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Page(value.items().stream().map(i->new Item(wireId(i.articleId()),i.title(),PlatformTime.formatBusinessIso(i.publishedAt()),i.publisherNameSnapshot(),i.publisher()==null?null:new Publisher(wireId(i.publisher().id()),i.publisher().displayName()),i.categoryId()==null?null:wireId(i.categoryId()))).toList(),value.nextCursor(),value.categoryOptions().stream().map(c->new Category(wireId(c.id()),c.displayName(),c.parentId()==null?null:wireId(c.parentId()))).toList()));
 }
 private static String wireId(Long id) { return id==null?null:id.toString(); }
}
