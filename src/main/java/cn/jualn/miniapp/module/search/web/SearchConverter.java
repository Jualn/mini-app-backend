package cn.jualn.miniapp.module.search.web;

import cn.jualn.miniapp.module.search.service.index.SearchHit;
import cn.jualn.miniapp.module.search.service.index.SearchPageQuery;
import cn.jualn.miniapp.module.search.service.index.SearchTabCount;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface SearchConverter {
    SearchPageQuery toQuery(SearchPageRequest query);

    List<SearchResultResponse> toResponses(List<SearchHit> list);

    List<SearchTabCountResponse> toTabResponses(List<SearchTabCount> list);
}
