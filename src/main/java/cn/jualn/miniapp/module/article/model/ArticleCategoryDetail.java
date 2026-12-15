package cn.jualn.miniapp.module.article.model;

import java.time.LocalDateTime;

public record ArticleCategoryDetail(Long id, Long parentId, String name, int displayOrder, boolean enabled, Long revision,
 LocalDateTime createdAt, LocalDateTime updatedAt, java.util.List<String> sceneCodes) {
 public ArticleCategoryDetail(Long id,Long parentId,String name,int displayOrder,boolean enabled,Long revision,LocalDateTime createdAt,LocalDateTime updatedAt) {this(id,parentId,name,displayOrder,enabled,revision,createdAt,updatedAt,java.util.List.of());}
}
