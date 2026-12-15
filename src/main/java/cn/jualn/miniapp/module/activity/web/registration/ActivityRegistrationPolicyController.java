package cn.jualn.miniapp.module.activity.web.registration;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationPolicyService;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationPolicyService.Eligibility;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationPolicyService.Policy;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationPolicyService.PolicyResource;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequiredArgsConstructor
public class ActivityRegistrationPolicyController {
    private final ActivityRegistrationPolicyService policies;

    @GetMapping("/v1/admin/activities/{activityId}/registration-policy")
    public ResponseEntity<Policy> get(@PathVariable @Positive long activityId) {
        return response(policies.get(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), activityId));
    }

    @PutMapping("/v1/admin/activities/{activityId}/registration-policy")
    public ResponseEntity<Policy> replace(@PathVariable @Positive long activityId,
                                         @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
                                         @RequestBody JsonNode body) {
        return response(policies.replace(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), activityId, ifMatch, body));
    }

    @GetMapping("/v1/activities/{activityId}/registration-eligibility")
    public ResponseEntity<Eligibility> eligibility(@PathVariable @Positive long activityId) {
        Long userId = UserContext.getUserId();
        if (userId == null) throw ContractProblemException.unauthorized("未登录或Token已过期");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(policies.eligibility(userId, activityId));
    }

    private ResponseEntity<Policy> response(PolicyResource result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(result.etag()).body(result.policy());
    }
}
