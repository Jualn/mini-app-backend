package cn.jualn.miniapp.module.article.service.read;

import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Live visibility has no positive existence cache: unpublish must affect the next API operation. */
@Service @RequiredArgsConstructor
public class ArticleVisibility {
 private final ArticleMapper mapper;
 public boolean visible(long id) { return mapper.visible(id); }
 public boolean exists(long id) {
     return mapper.exists(Wrappers.<Article>lambdaQuery().eq(Article::getId, id));
 }
}
