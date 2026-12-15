package cn.jualn.miniapp.module.user.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.user.bo.UserAuthBO;
import cn.jualn.miniapp.module.user.entity.UserProfile;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserSessionProfilesTest {
    private final UserProfileMapper mapper = mock(UserProfileMapper.class);
    private final UserAccountService accounts = mock(UserAccountService.class);
    private final UserSessionProfiles sessions = new UserSessionProfiles(mapper, accounts);

    @Test void currentRestrictionsComeFromTheAccountOwnerOnEveryRead() {
        when(mapper.selectById(7L)).thenReturn(UserProfile.builder().id(7L).nickname("name").status(1).build());
        when(accounts.getUserAuthInfo(7L)).thenReturn(UserAuthBO.builder().status(UserStatus.MUTED).build(),
                UserAuthBO.builder().status(UserStatus.BANNED).build());
        assertEquals(new UserSessionProfiles.Profile("name", UserStatus.MUTED), sessions.getUserProfile(7L));
        assertEquals(new UserSessionProfiles.Profile("name", UserStatus.BANNED), sessions.getUserProfile(7L));
        verify(mapper, times(2)).selectById(7L);
        verify(accounts, times(2)).getUserAuthInfo(7L);
    }

    @Test void missingProfilesDoNotFallBackToAnAccountOrCachedDisplayName() {
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ContractProblemException.class,
                () -> sessions.getUserProfile(7L)).getStatus());
        verifyNoInteractions(accounts);
    }
}
