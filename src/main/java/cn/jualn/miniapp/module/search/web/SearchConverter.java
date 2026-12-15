package cn.jualn.miniapp.module.search.web;

import cn.jualn.miniapp.common.mapper.EnumConverter;
import cn.jualn.miniapp.module.search.service.SearchPageQuery;
import cn.jualn.miniapp.module.search.service.SearchResult;
import cn.jualn.miniapp.module.search.service.SearchTabCount;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring" ,uses = {EnumConverter.class})
public interface SearchConverter {
    SearchPageQuery toQuery(SearchPageRequest query);

    List<SearchResultResponse> toResponses(List<SearchResult> list);

    List<SearchTabCountResponse> toTabResponses(List<SearchTabCount> list);
}
