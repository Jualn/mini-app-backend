package cn.jualn.miniapp.module.user.service.identity;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/** User owns service-account binding uniqueness, including ambiguous historical identities. */
@Service
@RequiredArgsConstructor
public class OfficialAccountIdentity {
    private final UserProfileMapper userProfileMapper;

    /** 未绑定时返回 null。 */
    public String getOfficialAccountOpenid(Long userId) {
        if (userId == null) {
            return null;
        }
        return userProfileMapper.selectMpOpenIdById(userId);
    }

    /** 未绑定时返回 null；历史关联有歧义时拒绝选择任意账号。 */
    public Long findUserIdByOfficialAccountOpenid(String mpOpenid) {
        if (!StringUtils.hasText(mpOpenid)) {
            return null;
        }
        List<Long> userIds = userProfileMapper.selectIdsByMpOpenid(mpOpenid);
        if (userIds.size() > 1) {
            throw ContractProblemException.conflict("conflict", "服务号身份存在重复关联，暂不能继续");
        }
        return userIds.isEmpty() ? null : userIds.get(0);
    }

    /** 同一身份重复绑定幂等；禁止替换已有身份或争用其他用户身份。 */
    @Transactional(rollbackFor = Exception.class)
    public void bindOfficialAccountIdentity(Long userId, String mpOpenid) {
        if (userId == null || !StringUtils.hasText(mpOpenid)) {
            throw ContractProblemException.conflict("conflict", "服务号身份关联参数不完整");
        }

        String current = userProfileMapper.selectMpOpenIdById(userId);
        if (mpOpenid.equals(current)) {
            return;
        }
        if (StringUtils.hasText(current)) {
            throw ContractProblemException.conflict("conflict", "当前用户已绑定其他服务号身份");
        }

        Long existingOwner = findUserIdByOfficialAccountOpenid(mpOpenid);
        if (existingOwner != null && !existingOwner.equals(userId)) {
            throw ContractProblemException.conflict("conflict", "该服务号身份已关联其他用户");
        }

        try {
            if (userProfileMapper.bindMpOpenidIfUnchanged(userId, mpOpenid) != 1) {
                throw ContractProblemException.conflict("conflict", "用户身份已变化，请重新发起绑定");
            }
        } catch (DuplicateKeyException conflict) {
            throw ContractProblemException.conflict("conflict", "该服务号身份已关联其他用户");
        }
    }
}
