package cn.jualn.miniapp.module.user.service.agreement;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.user.model.UserAgreementStatus;
import cn.jualn.miniapp.module.user.entity.UserAgreement;
import cn.jualn.miniapp.module.user.mapper.UserAgreementMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/** 当前用户协议同意记录的读写入口；持久化对象只留在本模块。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAgreementService {
    private final UserAgreementMapper userAgreementMapper;
    private final RedisService redisService;

    /**
     * 当前登录用户同意协议。
     */
    @Transactional(rollbackFor = Exception.class)
    public void agreeCurrentAgreement(String version) {
        Long userId = requireUserId();
        log.debug("[UserAgreementService.agreeCurrentAgreement][开始] userId={}", userId);
        if (!StringUtils.hasText(version)) {
            throw ContractProblemException.conflict("conflict", "协议版本不能为空");
        }

        UserAgreement userAgreement = userAgreementMapper.selectById(userId);
        if (userAgreement == null) {
            userAgreement = UserAgreement.builder()
                    .userId(userId)
                    .version(version)
                    .build();
            userAgreementMapper.insert(userAgreement);
        } else {
            userAgreement.setVersion(version);
            userAgreement.setAgreedAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE));
            userAgreementMapper.updateById(userAgreement);
        }

        redisService.delete(RedisKeyConstant.userAgreement(userId));
        log.debug("[UserAgreementService.agreeCurrentAgreement][完成] userId={}", userId);
    }

    /**
     * 查询当前登录用户协议记录。
     */
    public UserAgreementStatus getCurrentAgreement() {
        Long userId = requireUserId();
        String key = RedisKeyConstant.userAgreement(userId);
        UserAgreementStatus cached = redisService.get(key, UserAgreementStatus.class);
        if (cached != null) return cached;

        UserAgreement row = userAgreementMapper.selectById(userId);
        UserAgreementStatus agreement = row == null ? null : UserAgreementStatus.builder()
                .userId(row.getUserId()).version(row.getVersion()).agreedAt(row.getAgreedAt()).build();
        redisService.set(key, agreement, RedisKeyConstant.USER_AGREEMENT_TTL);
        return agreement;
    }

    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }
}
