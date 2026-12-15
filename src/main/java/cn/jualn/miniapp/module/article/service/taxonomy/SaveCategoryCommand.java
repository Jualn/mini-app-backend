package cn.jualn.miniapp.module.article.service.taxonomy;


public record SaveCategoryCommand(String name, Integer displayOrder, Boolean enabled, Long parentId, java.util.List<String> sceneCodes) {
 public SaveCategoryCommand(String name,Integer displayOrder,Boolean enabled,Long parentId) {this(name,displayOrder,enabled,parentId,null);}
 public SaveCategoryCommand(String name, Integer displayOrder, Boolean enabled) { this(name,displayOrder,enabled,null); }
}
