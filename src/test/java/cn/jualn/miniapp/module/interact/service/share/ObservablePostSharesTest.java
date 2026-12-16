package cn.jualn.miniapp.module.interact.service.share;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.interact.mapper.PostInteractionMapper;
import cn.jualn.miniapp.module.interact.mapper.ShareRecordMapper;
import cn.jualn.miniapp.module.interact.service.access.InteractionAccess;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ObservablePostSharesTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void replayAndConcurrentWinnerMustMatchAllEventFields(boolean race) {
        var access = mock(InteractionAccess.class);
        var facts = mock(PostInteractionMapper.class);
        var counter = mock(ShareRecordMapper.class);
        var shares = new InteractionShares(counter, mock(ArticleInteractions.class), access, facts);
        when(access.requireLogin()).thenReturn(23L);
        when(access.isCommunityTarget(TargetType.POST, 7L)).thenReturn(true);
        var same = new PostInteractionMapper.Share(7L, "WECHAT_SHARE_INVOKED", 1);
        var changed = new PostInteractionMapper.Share(7L, "WECHAT_SHARE_INVOKED", 2);
        if (race) {
            when(facts.share(23L, "key")).thenReturn(null, same, null, changed);
            doThrow(new DuplicateKeyException("duplicate"))
                    .when(facts).shareEvent(23L, "key", 7L, "WECHAT_SHARE_INVOKED", 1);
        } else {
            when(facts.share(23L, "key")).thenReturn(same, changed);
        }
        assertDoesNotThrow(() -> shares.share(TargetType.POST, 7L, 1, "WECHAT_SHARE_INVOKED", "key"));
        var conflict = assertThrows(ContractProblemException.class,
                () -> shares.share(TargetType.POST, 7L, 1, "WECHAT_SHARE_INVOKED", "key"));
        assertEquals("/problems/idempotency-key-reused", conflict.getType());
        verify(access, times(2)).guardPublic(TargetType.POST, 7L, true);
        verifyNoInteractions(counter);
    }
}
