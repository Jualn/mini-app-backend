package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Grant;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Source;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LearningTaskAuthorizationPolicyTest {
    final CurrentAuthorization reader = mock(CurrentAuthorization.class);
    final RbacCatalog catalog = mock(RbacCatalog.class);
    final LearningTaskAuthorizationPolicy policy = new LearningTaskAuthorizationPolicy(reader,catalog,mock(UserAccountService.class),mock(LearningTaskScopePolicy.class));

    Decision decision(Source source, boolean eligible, List<Grant> grants) {
        return new Decision(9,source,"version","catalog",LocalDateTime.now(),eligible,grants);
    }
    Grant grant(String namespace, String scope, String... permissions) {
        return new Grant("fixture","fixture",namespace,scope,List.of(permissions),null);
    }
    void ready(Grant... grants) {
        when(catalog.supports(eq("LEARNING_TASK"),any())).thenReturn(true);
        when(reader.current(9)).thenReturn(decision(Source.ASSIGNMENT,true,List.of(grants)));
    }
    @Test void implementedManagementSupportIsAvailableByDefault() {
        var production = new RbacCatalog();
        for (TaskAction action : TaskAction.values()) {
            if (Set.of(TaskAction.MY_READ,TaskAction.CONFIRM,TaskAction.SUBMIT).contains(action)) { continue; }
            assertTrue(production.supports("LEARNING_TASK",LearningTaskAuthorizationPolicy.permissions(action)));
        }
    }

    @Test void ordinaryAccountWithoutDutyCannotAuthorize() {
        when(catalog.supports(eq("LEARNING_TASK"),any())).thenReturn(true);
        when(reader.current(9)).thenReturn(decision(Source.ASSIGNMENT,true,List.of()));
        assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,TaskAction.CREATE));
    }
    @Test void catalogNotReleasedIsCanonicalDependency503EvenWithSyntheticGrant() {
        when(reader.current(9)).thenReturn(decision(Source.ASSIGNMENT,true,List.of(grant("LEARNING_TASK","GLOBAL","learning-task:edit"))));
        var problem = assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,TaskAction.CREATE));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,problem.getStatus());
        assertEquals("AUTHORIZATION",problem.getMessage());
    }
    @Test void allMappedOperationsRequireExactNamespaceAndPermission() {
        for (TaskAction action : TaskAction.values()) {
            if (Set.of(TaskAction.MY_READ,TaskAction.CONFIRM,TaskAction.SUBMIT).contains(action)) { continue; }
            var permissions = LearningTaskAuthorizationPolicy.permissions(action);
            ready(grant("LEARNING_TASK","GLOBAL",permissions.toArray(String[]::new)));
            assertDoesNotThrow(() -> policy.requireAdmin(9,action));
            ready(grant("ARTICLE","GLOBAL",permissions.toArray(String[]::new)));
            assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,action));
            ready(grant("LEARNING_TASK","ORGANIZATION",permissions.toArray(String[]::new)));
            assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,action));
        }
    }
    @Test void publishAndReviewRequireBothPermissions() {
        ready(grant("LEARNING_TASK","GLOBAL","learning-task:publish"));
        assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,TaskAction.PUBLISH));
        ready(grant("LEARNING_TASK","GLOBAL","learning-submission:review"));
        assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,TaskAction.REVIEW));
    }
    @Test void rootAdministrationPermissionCannotInventLearningDuty() {
        ready(grant("AUTHORIZATION","GLOBAL","authorization:manage"));
        assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,TaskAction.CREATE));
    }
    @Test void revocationAccountStateAndSourceFailureAreRechecked() {
        ready(grant("LEARNING_TASK","GLOBAL","learning-task:edit"));
        assertDoesNotThrow(() -> policy.requireAdmin(9,TaskAction.EDIT));
        when(reader.current(9)).thenReturn(decision(Source.ASSIGNMENT,true,List.of()));
        assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,TaskAction.EDIT));
        when(reader.current(9)).thenReturn(decision(Source.ASSIGNMENT,false,List.of(grant("LEARNING_TASK","GLOBAL","learning-task:edit"))));
        assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,TaskAction.EDIT));
        when(reader.current(9)).thenThrow(new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,"/problems/authorization-source-unavailable","unavailable"));
        var problem = assertThrows(ContractProblemException.class,() -> policy.requireAdmin(9,TaskAction.EDIT));
        assertEquals("/problems/learning-task-dependency-unavailable",problem.getType());
    }
    @Test void mappingMatchesEveryCanonicalManagementOperation() throws Exception {
        Map<String,TaskAction> actions = Map.ofEntries(
                Map.entry("listAdminLearningTasks",TaskAction.READ),Map.entry("getAdminLearningTask",TaskAction.READ),
                Map.entry("createLearningTask",TaskAction.CREATE),Map.entry("updateLearningTask",TaskAction.EDIT),
                Map.entry("previewLearningTaskAudience",TaskAction.PREVIEW),Map.entry("getLearningTaskAudiencePreview",TaskAction.PREVIEW),
                Map.entry("listLearningTaskAudiencePreviewMembers",TaskAction.PREVIEW),Map.entry("publishLearningTask",TaskAction.PUBLISH),
                Map.entry("addLearningTaskAssignments",TaskAction.ADD),Map.entry("adjustLearningTaskDeadline",TaskAction.DEADLINE),
                Map.entry("cancelLearningTask",TaskAction.CANCEL),Map.entry("closeLearningTask",TaskAction.CLOSE),
                Map.entry("revokeLearningTaskAssignment",TaskAction.REVOKE),Map.entry("listLearningTaskAssignments",TaskAction.READ),
                Map.entry("getAdminLearningTaskAssignment",TaskAction.ASSIGNMENT_READ),Map.entry("getLearningTaskStatistics",TaskAction.STATISTICS),
                Map.entry("listLearningTaskReviewQueue",TaskAction.REVIEW_QUEUE),Map.entry("getAdminLearningTaskSubmission",TaskAction.REVIEW_READ),
                Map.entry("getAdminLearningTaskFileAccess",TaskAction.REVIEW_READ),Map.entry("reviewLearningTaskSubmission",TaskAction.REVIEW));
        var contracts = Path.of(System.getenv().getOrDefault("JUALNCAMPUS_CONTRACTS_DIR", "../contracts"));
        var paths = new ObjectMapper().readTree(Files.readString(contracts.resolve("api/paths/learning-task.yaml")));
        int count = 0;
        for (var path : paths) {
            for (var operation : path) {
                var action = actions.get(operation.path("operationId").asText());
                if (action == null) { continue; }
                String description = operation.path("description").asText();
                var matcher = java.util.regex.Pattern.compile("(?:learning-task|learning-submission):[a-z-]+").matcher(description);
                Set<String> codes = new java.util.HashSet<>();
                while (matcher.find()) { codes.add(matcher.group()); }
                if (action == TaskAction.REVOKE) { codes.remove("learning-task:revoke-participated"); }
                if (action == TaskAction.ASSIGNMENT_READ) {
                    assertTrue(description.contains("LEARNING_WINDOW_MANAGE"));
                    assertTrue(description.contains("LEARNING_CREDIT_MANAGE"));
                    codes.add("learning-task:manage-window");
                    codes.add("learning-task:manage-credit");
                }
                if (action == TaskAction.ASSIGNMENT_READ || action == TaskAction.REVIEW_READ) {
                    assertTrue(description.contains("LEARNING_REVIEW_CORRECT"));
                    codes.add("learning-submission:correct");
                }
                assertEquals(codes,LearningTaskAuthorizationPolicy.permissions(action),operation.path("operationId").asText());
                count++;
            }
        }
        assertEquals(20,count);
    }
}
