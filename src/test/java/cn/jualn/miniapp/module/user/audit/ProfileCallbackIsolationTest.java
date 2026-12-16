package cn.jualn.miniapp.module.user.audit;

import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import org.junit.jupiter.api.Test;
import cn.jualn.miniapp.module.audit.api.AuditTarget;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import java.util.Set;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ProfileCallbackIsolationTest {
    @Test void latePassRejectAndRepeatedCallbacksNeverOverwriteOrNotifyNewProfiles() {
        var mapper = mock(UserProfileMapper.class); var cache = mock(RedisService.class); var notify = mock(NotifyService.class);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(UserProfileMapper.class, () -> mapper);
            context.registerBean(RedisService.class, () -> cache);
            context.registerBean(NotifyService.class, () -> notify);
            context.register(UserAvatarAuditCallback.class, UserBioAuditCallback.class,
                    UserNicknameAuditCallback.class, UserBackgroundAuditCallback.class);
            context.refresh();
            var callbacks = context.getBeansOfType(AbstractUserProfileAuditCallback.class).values();
            assertEquals(4, callbacks.size());
            assertEquals(Set.of(AuditScene.USER_AVATAR, AuditScene.USER_BIO, AuditScene.USER_NICKNAME,
                    AuditScene.USER_BACKGROUND), callbacks.stream()
                    .map(callback -> callback.getClass().getAnnotation(AuditTarget.class).value())
                    .collect(Collectors.toSet()));
            for (var callback : callbacks) {
                callback.onPass(7L, 1L); callback.onReject(7L, 1L, "synthetic reject");
                callback.onPass(7L, 2L); callback.onReject(7L, 1L, "replayed old reject");
            }
            verifyNoInteractions(mapper, cache, notify);
        }
    }
}
