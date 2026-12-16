package cn.jualn.miniapp.module.user.service.identity;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Reads a trusted mini-program identity without registration or binding capabilities. */
@Service
@RequiredArgsConstructor
public class MiniProgramIdentity {
    private final UserProfileMapper userProfileMapper;

    /**
     * 获取用户的微信小程序 openid。
     */
    public String getMiniOpenid(Long userId) {
        String openid = userProfileMapper.selectMiniOpenid(userId);
        if (openid == null) {
            throw ContractProblemException.notFound("用户不存在");
        }
        return openid;
    }
}
