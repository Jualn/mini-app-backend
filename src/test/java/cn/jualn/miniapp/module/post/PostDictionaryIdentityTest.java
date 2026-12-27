package cn.jualn.miniapp.module.post;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.admin.operation.service.AdminOperationLogService;
import cn.jualn.miniapp.module.post.entity.PostCategoryType;
import cn.jualn.miniapp.module.post.entity.PostDictionary;
import cn.jualn.miniapp.module.post.mapper.PostOrganizationMapper;
import cn.jualn.miniapp.module.post.model.PostCategory;
import cn.jualn.miniapp.module.post.model.PostTopic;
import cn.jualn.miniapp.module.post.service.PostCursorCodec;
import cn.jualn.miniapp.module.post.service.PostRepresentationTags;
import cn.jualn.miniapp.module.post.service.dictionary.PostDictionaryAuthorization;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.web.dictionary.PostDictionaryRequest;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostDictionaryIdentityTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PostDictionaryAuthorization auth = mock(PostDictionaryAuthorization.class);
    private final PostOrganizationMapper mapper = mock(PostOrganizationMapper.class);
    private final AdminOperationLogService audit = mock(AdminOperationLogService.class);
    private final PostOrganizationService service = new PostOrganizationService(
            auth, mapper, new PostRepresentationTags(json), new PostCursorCodec(), audit);

    @Test void topicCreationRequiresNoCodeAndKeepsIndependentIdsAndStrongTags() throws Exception {
        var ids = new AtomicLong(100);
        doAnswer(call -> {
            call.<PostDictionary>getArgument(0).setId(ids.incrementAndGet());
            return null;
        }).when(mapper).createTopic(any(PostDictionary.class));
        var body = json.readValue("{\"name\":\"shared name\"}", PostDictionaryRequest.class);
        var first = service.create(false, body.command(), 9L);
        var second = service.create(false, body.command(), 9L);
        var topic = (PostTopic) first.value();
        assertNotEquals(topic.id(), ((PostTopic) second.value()).id());
        assertNotEquals(first.etag(), second.etag());
        assertEquals("shared name", topic.name());
        assertEquals("ACTIVE", topic.status());
        assertEquals(0, topic.displayOrder());
        assertFalse(json.valueToTree(topic).has("code"));
        verify(auth, times(2)).write(9L);
        verify(audit).recordPostDictionaryChange(9L, "topic", topic.id(), null, first.etag());
    }

    @Test void categoryStillRequiresApplicableTypesAndReturnsIdBasedRepresentation() throws Exception {
        doAnswer(call -> {
            call.<PostDictionary>getArgument(0).setId(200L);
            return null;
        }).when(mapper).createCategory(any(PostDictionary.class));
        var type = new PostCategoryType();
        type.setCategoryId(200L);
        type.setPostType("MENTOR_QA");
        when(mapper.lockCategoryTypes(200L)).thenReturn(List.of(type));
        var invalid = json.readValue("{\"name\":\"category\"}", PostDictionaryRequest.class);
        assertThrows(ContractProblemException.class, () -> service.create(true, invalid.command(), 9L));
        verify(mapper, never()).createCategory(any());
        var body = json.readValue("{\"name\":\"category\",\"postTypes\":[\"MENTOR_QA\"]}", PostDictionaryRequest.class);
        var result = service.create(true, body.command(), 9L);
        var category = (PostCategory) result.value();
        assertEquals(200L, category.id());
        assertEquals(List.of("MENTOR_QA"), category.postTypes());
        assertFalse(json.valueToTree(category).has("code"));
        verify(mapper).addType(200L, "MENTOR_QA");
        verify(audit).recordPostDictionaryChange(9L, "post-category", 200L, null, result.etag());
    }

    @Test void retiredCodeIsAnUnknownRequestFieldRatherThanSilentlyIgnored() {
        var failure = assertThrows(JsonMappingException.class, () -> json.readValue(
                "{\"name\":\"valid\",\"code\":\"OLD\"}", PostDictionaryRequest.class));
        assertInstanceOf(ContractProblemException.class, failure.getCause());
    }
}
