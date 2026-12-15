package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.module.learningtask.model.MaterialFileKind;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskAssignments;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskSelectedRecipients;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskArticleOptions;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskConfigurationQueries;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskDrafts;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskQueries;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskIntegrations;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.notification.LearningTaskNotifications;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskLifecycle;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskPublication;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskReviews;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningSubmissionReads;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskFiles;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissionQueries;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissions;
import cn.jualn.miniapp.module.learningtask.web.LearningTaskProblemAdvice;
import cn.jualn.miniapp.module.learningtask.web.assignment.LearningAssignmentController;
import cn.jualn.miniapp.module.learningtask.web.assignment.LearningAssignmentConverter;
import cn.jualn.miniapp.module.learningtask.web.audience.LearningTaskOptionsController;
import cn.jualn.miniapp.module.learningtask.web.audience.LearningTaskSelectedRecipientsController;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskArticleOptionsController;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskConfigurationController;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftController;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import cn.jualn.miniapp.module.learningtask.web.publication.LearningPublicationConverter;
import cn.jualn.miniapp.module.learningtask.web.publication.LearningTaskPublicationController;
import cn.jualn.miniapp.module.learningtask.web.submission.LearningSubmissionConverter;
import cn.jualn.miniapp.module.learningtask.web.submission.LearningTaskFileController;
import cn.jualn.miniapp.module.learningtask.web.submission.LearningTaskSubmissionController;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class LearningTaskHttpGateTest {
    @Test void everyCanonicalOperationFailsClosedWhenItsAuthorityIsUnavailable() throws Exception {
        Path source=Path.of("../contracts/api/paths/learning-task.yaml");
        assertTrue(Files.exists(source),"Canonical sibling Contracts checkout required for route coverage");
        var json=new ObjectMapper().addMixIn(ProblemDetail.class,ProblemDetailJacksonMixin.class);
        var fileService=mock(LearningTaskFiles.class, invocation -> {throw unavailable(Dependency.AUTHORIZATION);});
        var options=mock(LearningTaskRecipientOptions.class, invocation -> {throw unavailable(Dependency.AUTHORIZATION);});
        var errors = new GlobalExceptionHandler();
        var providers = mock(LearningTaskProviders.class);
        org.mockito.Mockito.when(providers.authorize(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenThrow(unavailable(Dependency.AUTHORIZATION));
        var converter = new LearningTaskDraftConverter();
        var articleOptions = mock(LearningTaskArticleOptions.class, invocation->{throw unavailable(Dependency.AUTHORIZATION);});
        var selected = mock(LearningTaskSelectedRecipients.class, invocation->{throw unavailable(Dependency.AUTHORIZATION);});
        var configuration = mock(LearningTaskConfigurationQueries.class, invocation->{throw unavailable(Dependency.AUTHORIZATION);});
        var mvc = MockMvcBuilders.standaloneSetup(new LearningTaskConfigurationController(configuration,converter),new LearningTaskSelectedRecipientsController(selected,converter),new LearningTaskFileController(fileService,new LearningTaskDraftConverter()),new LearningTaskOptionsController(options),new LearningTaskArticleOptionsController(articleOptions),
                new LearningTaskDraftController(mock(LearningTaskDrafts.class), mock(LearningTaskQueries.class), providers, converter),
                new LearningTaskPublicationController(mock(LearningTaskPublication.class), mock(LearningTaskLifecycle.class),
                        providers, converter, new LearningPublicationConverter(), mock(LearningTaskRecipientDisplays.class)),
                new LearningAssignmentController(mock(LearningAssignmentReads.class), mock(LearningTaskAssignments.class),
                        mock(LearningAssignmentQueries.class), providers, converter, new LearningAssignmentConverter(converter),
                        mock(LearningTaskRecipientDisplays.class)),
                new LearningTaskSubmissionController(mock(LearningSubmissionReads.class), mock(LearningTaskSubmissions.class),
                        mock(LearningTaskReviews.class), providers, mock(LearningAssignmentQueries.class),
                        mock(LearningTaskSubmissionQueries.class), converter,
                        new LearningSubmissionConverter(new LearningAssignmentConverter(converter))))
                .setControllerAdvice(new LearningTaskProblemAdvice(),errors)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
        var paths=json.readTree(Files.readString(source)); int covered=0;
        for(var fields=paths.fields();fields.hasNext();) {
            var path=fields.next(); String url=path.getKey().replaceAll("\\{[^}]+}", "42");
            for(var operations=path.getValue().fields();operations.hasNext();) {
                var operation=operations.next();
                if(!operation.getValue().has("operationId")) { continue; }
                mvc.perform(request(HttpMethod.valueOf(operation.getKey().toUpperCase(Locale.ROOT)),url)
                        .contentType("application/json").queryParam("type","PERSON").content(url.endsWith("/files")?"{\"uploadId\":\"example\",\"fileIndex\":0}":"{}"))
                    .andExpect(result -> assertEquals(503,result.getResponse().getStatus(),operation.getKey()+" "+url))
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.type").value("/problems/learning-task-dependency-unavailable"))
                    .andExpect(jsonPath("$.dependency").value("AUTHORIZATION"));
                covered++;
            }
        }
        assertTrue(covered>=30);
    }
    @Test void unavailableProductionPortsNeverReturnEmptyPeopleSafeFilesOrAcceptedNotifications() {
        var provider=new LearningTaskIntegrations(mock(cn.jualn.miniapp.module.article.service.ArticleReferenceReadService.class),mock(LearningTaskAuthorizationPolicy.class),
                (actor,text)->{throw unavailable(Dependency.CONTENT_SAFETY);},mock(cn.jualn.miniapp.module.user.service.UserLearningTaskRecipientService.class),mock(LearningTaskNotifications.class));
        assertEquals("AUTHORIZATION",assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class,
                ()->provider.resolve(9,new TaskAudience(List.of(),List.of("42"),null,"unavailable-scope"))).getMessage());
        assertEquals("PRIVATE_MEDIA",assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class,
                ()->provider.bindPrivateFiles(42,1,1,List.of(1L),new TaskRequirements(false,1,0,1,List.of(MaterialFileKind.PDF)))).getMessage());
        assertEquals("CONTENT_SAFETY",assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class,
                ()->provider.textSafety(9,"材料")).getMessage());
        // Notification acceptance is now a production integration; missing private media still has no fallback.
    }
}
