package cn.jualn.miniapp.module.user.web.agreement;

import cn.jualn.miniapp.module.user.model.UserAgreementStatus;
import cn.jualn.miniapp.module.user.service.agreement.UserAgreementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/v1/users")
@RequiredArgsConstructor
public class UserAgreementController {
    private final UserAgreementService userAgreements;

    /**
     * 当前登录用户同意协议。
     *
     * @param req 协议同意请求
     * @return 提交结果
     */
    @PostMapping("/me/agreement")
    public ResponseEntity<Void> agreeAgreement(@Valid @RequestBody UserAgreementRequest req) {
        userAgreements.agreeCurrentAgreement(req.getVersion());
        return ResponseEntity.noContent().build();
    }

    /**
     * 获取当前登录用户协议同意状态。
     *
     * @return 协议状态
     */
    @GetMapping("/me/agreement")
    public ResponseEntity<UserAgreementStatusResponse> getCurrentAgreementStatus() {
        UserAgreementStatus agreement = userAgreements.getCurrentAgreement();
        if (agreement == null) {
            return ResponseEntity.ok(UserAgreementStatusResponse.builder().agreed(false).build());
        }
        return ResponseEntity.ok(UserAgreementStatusResponse.builder()
                .agreed(true).version(agreement.getVersion()).agreedAt(agreement.getAgreedAt()).build());
    }

}
