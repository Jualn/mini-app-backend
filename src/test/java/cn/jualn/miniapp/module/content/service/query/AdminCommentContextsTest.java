package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.content.mapper.AdminCommentContextRow;
import cn.jualn.miniapp.module.content.mapper.AdminContentMapper;
import cn.jualn.miniapp.module.content.model.ManagementTarget;
import cn.jualn.miniapp.module.content.web.AdminContentItemResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminCommentContextsTest {
    private final AdminContentMapper mapper = mock(AdminContentMapper.class);

    @Test void noPostReadOrGrowthBusinessTargetCannotExposeRelationFacts() {
        var activity = item(1L, "ACTIVITY", "PLATFORM");
        when(mapper.selectCommentContexts(List.of(1L), false)).thenReturn(List.of(row(1L,"ACTIVITY")));
        AdminCommentContexts.attach(mapper, decision("ACTIVITY"), List.of(activity));
        assertEquals("ACTIVITY",activity.getCommentContext().targetKind());
        assertNull(activity.getCommentContext().targetId());
        assertNull(activity.getCommentContext().parentContentPreview());
        var growth = item(2L, "POST", "ORGANIZATION");
        when(mapper.selectCommentContexts(List.of(2L),true)).thenReturn(List.of(row(2L,"POST")));
        AdminCommentContexts.attach(mapper, decision("POST"), List.of(growth));
        assertNull(growth.getCommentContext().targetId());
        assertNull(growth.getCommentContext().targetTitle());
        assertNull(growth.getCommentContext().parentAuthorName());
    }

    @Test void missingOrMismatchedRelationIsOmittedAndPostsDoNotReadCommentFacts() {
        var post=item(1L,"POST","PLATFORM"); post.setType("post");
        AdminCommentContexts.attach(mapper,decision("POST"),List.of(post));
        verifyNoInteractions(mapper);
        var comment=item(2L,"POST","PLATFORM");
        when(mapper.selectCommentContexts(List.of(2L),true)).thenReturn(List.of(row(2L,"ACTIVITY")));
        AdminCommentContexts.attach(mapper,decision("POST"),List.of(comment));
        assertNull(comment.getCommentContext());
    }

    @Test void unavailableFieldsDoNotSerializeAsAmbiguousNulls() {
        var response = new AdminContentItemResponse.CommentContext("POST", "REPLY", null,null,null,null,null,null);
        var json = new ObjectMapper().valueToTree(response);
        assertEquals("POST",json.get("targetKind").asText());
        assertEquals("REPLY",json.get("level").asText());
        assertEquals(2,json.size());
    }

    private static AdminContentItem item(long id, String namespace, String scope) {
        var item=new AdminContentItem(); item.setId(id); item.setType("comment");
        item.setManagementTarget(new ManagementTarget(namespace,new ManagementTarget.BusinessTarget(scope,
                "ORGANIZATION".equals(scope)?"branch-a":null)));
        return item;
    }
    private static AdminCommentContextRow row(long id, String kind) {
        var row=new AdminCommentContextRow(); row.setCommentId(id); row.setTargetKind(kind); row.setLevel("REPLY");
        row.setTargetId(9L); row.setTargetTitle("private title"); row.setTargetContentPreview("private post");
        row.setParentCommentId(8L); row.setParentContentPreview("private reply"); row.setParentAuthorName("private identity");
        return row;
    }
    private static RbacModels.Decision decision(String namespace) {
        return new RbacModels.Decision(1,RbacModels.Source.ASSIGNMENT,"v","c",LocalDateTime.now(),true,
                List.of(new RbacModels.Grant("a","reader",namespace,"GLOBAL",List.of("content:read"),null)));
    }
}
