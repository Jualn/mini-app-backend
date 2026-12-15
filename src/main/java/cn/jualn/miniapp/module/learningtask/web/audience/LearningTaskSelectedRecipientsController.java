package cn.jualn.miniapp.module.learningtask.web.audience;

import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskSelectedRecipients;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class LearningTaskSelectedRecipientsController {
    private final LearningTaskSelectedRecipients recipients;

    @GetMapping("/v1/admin/learning-tasks/{taskId}/selected-recipients")
    public ResponseEntity<LearningTaskSelectedRecipients.Page> list(@PathVariable String taskId,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int pageSize) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(recipients.list(TaskHttpValues.taskId(taskId), cursor, pageSize));
    }
}
