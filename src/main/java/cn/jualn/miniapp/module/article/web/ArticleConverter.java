package cn.jualn.miniapp.module.article.web;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.article.model.ArticleCategoryDetail;
import cn.jualn.miniapp.module.article.model.ArticleDetail;
import cn.jualn.miniapp.module.article.model.ArticlePublisherSnapshot;
import cn.jualn.miniapp.module.article.model.ArticleSource;
import cn.jualn.miniapp.module.article.model.ArticleStatistics;
import cn.jualn.miniapp.module.article.model.ArticleSummary;
import cn.jualn.miniapp.module.article.web.ArticleRepresentations.*;
import cn.jualn.miniapp.module.media.api.attachment.AttachmentResponse;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import java.time.*;
import org.springframework.stereotype.Component;

@Component
public class ArticleConverter {
 /** Wire IDs remain opaque. A valid but unallocated spelling resolves to no resource, not a numeric binding error. */
 public static long lookupId(String value) {
  return cn.jualn.miniapp.common.web.ResourceLookupIds.path(value);
 }
 public static Long optionalLookupId(String value) {
  return cn.jualn.miniapp.common.web.ResourceLookupIds.optionalQuery(value);
 }
 public static Boolean optionalIncludeChildren(String value) {
  if(value==null) return null;
  if(!value.equals("true") && !value.equals("false")) cn.jualn.miniapp.common.web.StrictJsonFields.invalidQuery("#/includeChildren","Boolean true or false required");
  return Boolean.valueOf(value);
 }
 public static boolean deletedFilter(String value) {
  if(value==null || "false".equals(value)) return false;
  if("true".equals(value)) return true;
  cn.jualn.miniapp.common.web.StrictJsonFields.invalidQuery("#/deleted","Boolean true or false required");return false;
 }
 public static String id(Long id) { return id==null?null:id.toString(); }
 public static String time(LocalDateTime time) { return PlatformTime.formatBusinessIso(time); }
 public Category category(ArticleCategoryDetail c) { return new Category(id(c.id()),id(c.parentId()),c.name(),c.displayOrder(),c.enabled(),time(c.createdAt()),time(c.updatedAt()),c.sceneCodes()); }
 public Publisher publisher(ArticlePublisherSnapshot p) { return new Publisher(id(p.id()),p.displayName(),time(p.updatedAt()),operator(p.updatedBy())); }
 public Operator operator(Long id) { return new Operator("ADMIN",id(id)); }
 public Statistics statistics(ArticleStatistics s) { return new Statistics(s.viewCount(),s.likeCount(),s.commentCount(),s.shareCount()); }
 private SourceResponse source(ArticleSource value) {
  return value == null ? null : new SourceResponse(value.name(), value.url());
 }
 public AdminDetail admin(ArticleDetail a) { return new AdminDetail(id(a.id()),a.title(),a.summary(),id(a.categoryId()),a.publisherOrgId()==null?id(a.publisherId()):null,
  id(a.coverAttachmentId()),a.body(),a.commentsEnabled(),a.plainText(),a.publishStatus(),time(a.publishedAt()),time(a.lastPublishedAt()),time(a.createdAt()),time(a.updatedAt()),operator(a.createdBy()),operator(a.updatedBy()),a.publisherOrgId(),a.publisherNameSnapshot(),a.attachmentIds().stream().map(String::valueOf).toList(),source(a.source()),time(a.deletedAt()),a.deletedBy()==null?null:operator(a.deletedBy())); }
 public AdminSummary adminSummary(ArticleDetail a) { return new AdminSummary(id(a.id()),a.title(),a.summary(),id(a.categoryId()),a.publisherOrgId()==null?id(a.publisherId()):null,
  id(a.coverAttachmentId()),a.commentsEnabled(),a.publishStatus(),time(a.publishedAt()),time(a.lastPublishedAt()),time(a.createdAt()),time(a.updatedAt()),a.publisherOrgId(),a.publisherNameSnapshot(),time(a.deletedAt()),a.deletedBy()==null?null:operator(a.deletedBy())); }
 public Summary summary(ArticleSummary a) { return new Summary(id(a.id()),a.title(),a.summary(),cover(a.coverAttachmentId(),a.media()),category(a.category()),
  a.publisherOrgId()==null?new PublicPublisher(id(a.publisherId()),a.publisher().displayName()):null,time(a.publishedAt()),a.commentsEnabled(),statistics(a.statistics()),a.publisherOrgId(),a.publisherNameSnapshot()); }
 public Detail detail(ArticleDetail a) { return new Detail(id(a.id()),a.title(),a.summary(),cover(a.coverAttachmentId(),a.media()),category(a.category()),
  a.publisherOrgId()==null?new PublicPublisher(id(a.publisherId()),a.publisher().displayName()):null,time(a.publishedAt()),a.commentsEnabled(),statistics(a.statistics()),
  a.body(),a.plainText(),a.media().stream().filter(m->java.util.Set.of("IMAGE","VIDEO").contains(m.getKind())).map(this::attachment).toList(),a.publisherOrgId(),a.publisherNameSnapshot(),a.attachmentIds().stream().map(id->a.media().stream().filter(m->id.equals(m.getId())).findFirst().map(this::attachment).orElseThrow(()->new IllegalStateException("Article document reference is missing"))).toList(),source(a.source())); }
 private AttachmentResponse cover(Long coverId,java.util.List<AttachmentMetadata> media) { return coverId==null?null:media.stream().filter(m->coverId.equals(m.getId())).findFirst().map(this::attachment).orElseThrow(()->new IllegalStateException("Article cover reference is missing")); }
 public AttachmentResponse attachment(AttachmentMetadata a) {
  return new cn.jualn.miniapp.module.media.api.attachment.AttachmentConverter().toVO(a);
 }
}
