package cn.jualn.miniapp.module.search.mapper;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.search.entity.SearchDoc;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SearchDocMapper extends BaseMapper<SearchDoc> {

    /** Search-owned parameter projection for the cross-table visibility predicate. */
    record Visibility(String person, List<String> organizations) {}

    record HitRow(TargetType targetType, Long targetId, String title, String summary,
                  Integer likeCount, Integer commentCount, Integer viewCount, LocalDateTime publishedAt) {}

    record CountRow(TargetType targetType, Long count) {}

    int upsert(@Param("targetType") Integer targetType,
               @Param("targetId") Long targetId,
               @Param("searchText") String searchText,
               @Param("status") Integer status,
               @Param("publishedAt") LocalDateTime publishedAt);

    int deleteByTarget(@Param("targetType") Integer targetType,
                       @Param("targetId") Long targetId);

    List<HitRow> selectSearchResults(@Param("keyword") String keyword,
                                     @Param("targetType") Integer targetType,
                                     @Param("lastPublishedAt") LocalDateTime lastPublishedAt,
                                     @Param("lastId") Long lastId,
                                     @Param("limit") Integer limit,
                                     @Param("visibility") Visibility visibility);

    List<CountRow> selectTabCounts(@Param("keyword") String keyword, @Param("visibility") Visibility visibility);
}
