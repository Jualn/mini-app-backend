package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.AudiencePreview;
import cn.jualn.miniapp.module.learningtask.model.PreviewMember;
import cn.jualn.miniapp.module.learningtask.model.PublicationPurpose;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskLifecycle;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskPublication;
import cn.jualn.miniapp.module.learningtask.service.publication.PreviewAudienceCommand;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import cn.jualn.miniapp.module.learningtask.web.publication.LearningPublicationConverter;
import cn.jualn.miniapp.module.learningtask.web.publication.LearningTaskPublicationController;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LearningTaskPreviewHttpTest {
    @Test void createdReplayedAndReadPreviewHaveTheSameStrongEtag() throws Exception {
        var service=mock(LearningTaskPublication.class);
        var preview=new AudiencePreview(7,1,PublicationPurpose.PUBLISH,List.of(2L,5L).stream().map(user->new PreviewMember(AssignmentSubject.account(user),"AVAILABLE",user,null,false)).toList(),2,0,
                LocalDateTime.of(2026,10,17,22,0),LocalDateTime.of(2026,10,17,22,5),0);
        var result=preview;
        when(service.preview(eq(1L),any(PreviewAudienceCommand.class),anyString(),anyString())).thenReturn(result);
        when(service.preview(1L,7L)).thenReturn(result);
        var mvc=MockMvcBuilders.standaloneSetup(new LearningTaskPublicationController(service,mock(LearningTaskLifecycle.class),
                mock(TestTaskPorts.class),new LearningTaskDraftConverter(),new LearningPublicationConverter(),
                mock(LearningTaskRecipientDisplays.class))).build();
        String etag = null;
        for(int attempt=0;attempt<2;attempt++) {
            var response = mvc.perform(post("/v1/admin/learning-tasks/1/audience-previews").contentType("application/json").accept("application/json")
                    .header("If-Match","\"learning-task-1-v2\"").header("Idempotency-Key","same-request")
                    .content("{\"purpose\":\"PUBLISH\",\"audience\":{\"accounts\":{\"userIds\":[\"2\",\"5\"]}}}"))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("ETag", org.hamcrest.Matchers.matchesPattern("\"[^\"\\r\\n]+\"")))
                    .andExpect(header().string("Location","/v1/admin/learning-tasks/1/audience-previews/7"))
                    .andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.firstPage.page").value(1))
                    .andExpect(jsonPath("$.firstPage.pageSize").value(20))
                    .andExpect(jsonPath("$.firstPage.totalItems").value(2))
                    .andExpect(jsonPath("$.firstPage.items.length()").value(2))
                    .andReturn().getResponse();
            if (etag == null) etag = response.getHeader("ETag");
            else org.junit.jupiter.api.Assertions.assertEquals(etag, response.getHeader("ETag"));
        }
        mvc.perform(get("/v1/admin/learning-tasks/1/audience-previews/7").accept("application/json"))
                .andExpect(status().isOk()).andExpect(header().string("ETag",etag))
                .andExpect(jsonPath("$.resolvedCount").value(2))
                .andExpect(jsonPath("$.firstPage").doesNotExist());
    }
}
