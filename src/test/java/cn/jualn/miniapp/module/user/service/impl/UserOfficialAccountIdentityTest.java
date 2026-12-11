package cn.jualn.miniapp.module.user.service.impl;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserOfficialAccountIdentityTest {

    @Mock UserProfileMapper profileMapper;
    @InjectMocks cn.jualn.miniapp.module.user.service.UserWechatIdentityService service;

    @Test
    void bind_isIdempotentForSameIdentity() {
        when(profileMapper.selectMpOpenIdById(42L)).thenReturn("openid-1");
        service.bindOfficialAccountIdentity(42L, "openid-1");
        verify(profileMapper, never()).bindMpOpenidIfUnchanged(42L, "openid-1");
    }

    @Test
    void bind_rejectsReplacementAndCrossUserConflict() {
        when(profileMapper.selectMpOpenIdById(42L)).thenReturn("old-openid");
        assertThrows(ContractProblemException.class,
                () -> service.bindOfficialAccountIdentity(42L, "new-openid"));

        when(profileMapper.selectMpOpenIdById(43L)).thenReturn(null);
        when(profileMapper.selectIdsByMpOpenid("owned-openid")).thenReturn(List.of(99L));
        assertThrows(ContractProblemException.class,
                () -> service.bindOfficialAccountIdentity(43L, "owned-openid"));
    }

    @Test
    void find_rejectsAmbiguousHistoricalIdentity() {
        when(profileMapper.selectIdsByMpOpenid("duplicate")).thenReturn(List.of(1L, 2L));
        assertThrows(ContractProblemException.class,
                () -> service.findUserIdByOfficialAccountOpenid("duplicate"));
    }
}
