package cn.jualn.miniapp.module.user.service.impl;

import cn.jualn.miniapp.module.user.service.profile.CurrentProfile;
import cn.jualn.miniapp.module.user.web.profile.UserController;
import cn.jualn.miniapp.module.user.web.profile.UserConverter;
import cn.jualn.miniapp.module.user.web.profile.UserProfileUpdateRequest;
import cn.jualn.miniapp.module.user.service.UserService;
import cn.jualn.miniapp.module.user.service.profile.UserProfiles;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Legacy response compatibility; invariants now have real MySQL coverage in EffectiveProfileDatabaseTest. */
class UserProfileUpdateTest {
    @Test void presentationKeepsTheThreeExistingAccountStatesAndOrderedCapabilities() {
        var mapping = Mappers.getMapper(UserConverter.class);
        for (var status : UserStatus.values()) {
            var response = mapping.toResponse(CurrentProfile.builder().status(status).build());
            assertEquals(status.getCode(), response.getStatus());
            assertEquals(status.getDesc(), response.getStatusDesc());
            assertEquals(status == UserStatus.MUTED, response.getMuted());
            assertEquals(status == UserStatus.BANNED, response.getBanned());
            assertEquals(switch (status) {
                case NORMAL -> List.of("profile:edit", "post:create", "comment:create");
                case MUTED -> List.of("profile:edit");
                case BANNED -> List.of();
            }, response.getCapabilities());
        }
    }

    @Test void controllerStillReturnsLegacyAccountRepresentation() {
        UserProfiles service = mock(UserProfiles.class);
        when(service.updateCurrentProfile(any())).thenReturn(CurrentProfile.builder().id(7L)
                .nickname("最终昵称").avatarUrl("https://media.example/avatar").bio("简介")
                .status(UserStatus.NORMAL).build());
        var request = new UserProfileUpdateRequest(); request.setNickname("最终昵称");
        var response = new UserController(service, mock(UserService.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.user.service.UserAgreementService.class), Mappers.getMapper(UserConverter.class)).updateCurrentProfile(request);
        assertEquals(7L, response.getBody().getId());
        assertEquals("最终昵称", response.getBody().getNickname());
        assertEquals("https://media.example/avatar", response.getBody().getAvatarUrl());
        assertNotNull(response.getBody().getCapabilities());
        verify(service).updateCurrentProfile(any()); verify(service, never()).getCurrentProfile();
    }
}
