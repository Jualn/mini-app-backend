package cn.jualn.miniapp.module.learningtask.web.credit;

import cn.jualn.miniapp.module.learningtask.service.credit.LearningCreditOptions;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.PlanOption;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class LearningTaskPointsOptionsController {
    private final LearningCreditOptions credits;

    public record OptionsResponse(List<PlanOption> items, String nextCursor) {}

    @GetMapping("/v1/admin/learning-tasks/points-options")
    ResponseEntity<OptionsResponse> options(@RequestParam String organizationId, @RequestParam(defaultValue = "50") int limit,
                              @RequestParam(required = false) String cursor) {
        var page = credits.options(organizationId, limit, cursor);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new OptionsResponse(page.items(), page.nextCursor()));
    }
}
