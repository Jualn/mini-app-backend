package cn.jualn.miniapp.common.web;

import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.module.search.web.SearchController;
import cn.jualn.miniapp.module.search.web.SearchConverter;
import cn.jualn.miniapp.module.search.service.index.IndexedSearch;
import cn.jualn.miniapp.module.search.service.post.PostSearch;
import cn.jualn.miniapp.module.search.service.post.PostSearchQuery;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ActivitySearchRetirementMvcTest {
    @Test
    void retiredActivityRouteIsAbsentAndPostSearchStillWorks() throws Exception {
        var service = mock(PostSearch.class);
        var indexed = mock(IndexedSearch.class);
        var mvc = MockMvcBuilders.standaloneSetup(new SearchController(service, indexed, org.mapstruct.factory.Mappers.getMapper(SearchConverter.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/v1/search/activities").param("keyword", "robot")).andExpect(status().isNotFound());
        verifyNoInteractions(service, indexed);
        when(service.searchPosts(any())).thenReturn(PageResult.of(List.of(), false));
        mvc.perform(get("/v1/search/posts").param("keyword", "robot"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"list":[],"hasMore":false,"nextCursor":null}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
        verify(service).searchPosts(new PostSearchQuery("robot", null, null));
        mvc.perform(get("/v1/search/posts").param("keyword", "java")
                        .param("lastId", "97").param("pageSize", "5")).andExpect(status().isOk());
        verify(service).searchPosts(new PostSearchQuery("java", 97L, 5));
        mvc.perform(get("/v1/search/posts").param("keyword", " ")).andExpect(status().isBadRequest());
        verifyNoMoreInteractions(service, indexed);
    }
}
