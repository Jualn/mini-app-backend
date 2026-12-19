package cn.jualn.miniapp.module.interact.service.count;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.infrastructure.cache.RedisPendingDeltas;
import cn.jualn.miniapp.module.interact.api.InteractionSubject;
import cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;

import static org.mockito.Mockito.*;

class InteractCountSyncTaskTest {
    private static final String INDEX = RedisKeyConstant.VIEW_DIRTY_SET;
    private final RedisPendingDeltas redis = mock(RedisPendingDeltas.class);
    private final InteractionSubjects subjects = mock(InteractionSubjects.class);
    private final InteractCountSyncTask task = new InteractCountSyncTask(redis, subjects);

    @Test
    void aSuccessNeverClearsTheNextMarkerAndATakenDeltaCannotBeAppliedTwice() {
        String key = RedisKeyConstant.viewDelta("exam", 10L);
        var events = mock(InteractionSubject.class);
        when(subjects.require(TargetType.EXAM)).thenReturn(events);
        when(redis.sampleMembers(INDEX, 512)).thenReturn(Set.of(key));
        when(redis.takePendingDelta(key, INDEX)).thenReturn(2L, 0L, 1L);
        when(events.incrementViews(10L, 2L)).thenAnswer(call -> {
            redis.addPendingDelta(key, INDEX, 1, RedisKeyConstant.VIEW_DELTA_TTL);
            return 1;
        });
        when(events.incrementViews(10L, 1L)).thenReturn(1);

        task.syncInteractCounts();
        task.syncInteractCounts();
        task.syncInteractCounts();

        verify(events).incrementViews(10L, 2L);
        verify(events).incrementViews(10L, 1L);
        verifyNoMoreInteractions(events);
        verify(redis, times(3)).sampleMembers(INDEX, 512);
        verify(redis, times(3)).takePendingDelta(key, INDEX);
        verify(redis).addPendingDelta(key, INDEX, 1, RedisKeyConstant.VIEW_DELTA_TTL);
        verifyNoMoreInteractions(redis);
    }

    @Test
    void onlyDefinitelyUnappliedDeltasAreRestoredAndOneFailureDoesNotStopTheBatch() {
        var activity = mock(InteractionSubject.class);
        var post = mock(InteractionSubject.class);
        when(subjects.require(TargetType.ACTIVITY)).thenReturn(activity);
        when(subjects.require(TargetType.POST)).thenReturn(post);
        var noRows = RedisKeyConstant.viewDelta("activity", 1L);
        var rejected = RedisKeyConstant.viewDelta("activity", 2L);
        var unknown = RedisKeyConstant.viewDelta("activity", 3L);
        var redisUnknown = RedisKeyConstant.viewDelta("activity", 4L);
        var next = RedisKeyConstant.viewDelta("post", 5L);
        var keys = new LinkedHashSet<>(List.of(noRows, rejected, unknown, redisUnknown, next));
        when(redis.sampleMembers(INDEX, 512)).thenReturn(keys);
        for (var key : keys) when(redis.takePendingDelta(key, INDEX)).thenReturn(key.equals(redisUnknown) ? null : 4L);
        when(activity.incrementViews(1L, 4L)).thenReturn(0);
        when(activity.incrementViews(2L, 4L)).thenThrow(new PessimisticLockingFailureException("statement rejected"));
        when(activity.incrementViews(3L, 4L)).thenThrow(new IllegalStateException("response lost"));
        when(redis.addPendingDelta(rejected, INDEX, 4L, RedisKeyConstant.VIEW_DELTA_TTL)).thenReturn(false);
        when(post.incrementViews(5L, 4L)).thenReturn(1);

        task.syncInteractCounts();

        verify(redis).sampleMembers(INDEX, 512);
        for (var key : keys) verify(redis).takePendingDelta(key, INDEX);
        verify(redis, never()).addPendingDelta(eq(noRows), eq(INDEX), anyLong(), any());
        verify(redis).addPendingDelta(rejected, INDEX, 4L, RedisKeyConstant.VIEW_DELTA_TTL);
        verifyNoMoreInteractions(redis);
        for (long id = 1; id <= 3; id++) verify(activity).incrementViews(id, 4L);
        verifyNoMoreInteractions(activity);
        verify(post).incrementViews(5L, 4L);
    }

    @Test
    void databaseUnavailableRestoresTheClaimAndLeavesUntakenTargetsForTheNextScan() {
        var subject = mock(InteractionSubject.class);
        var first = RedisKeyConstant.viewDelta("activity", 1L);
        var remaining = RedisKeyConstant.viewDelta("activity", 2L);
        when(subjects.require(TargetType.ACTIVITY)).thenReturn(subject);
        when(redis.sampleMembers(INDEX, 512))
                .thenReturn(new LinkedHashSet<>(List.of(first, remaining)));
        when(redis.takePendingDelta(first, INDEX)).thenReturn(4L);
        when(redis.takePendingDelta(remaining, INDEX)).thenReturn(6L);
        when(redis.addPendingDelta(first, INDEX, 4L, RedisKeyConstant.VIEW_DELTA_TTL)).thenReturn(true);
        when(subject.incrementViews(1L, 4L))
                .thenThrow(new CannotGetJdbcConnectionException("not connected"))
                .thenReturn(1);
        when(subject.incrementViews(2L, 6L)).thenReturn(1);

        task.syncInteractCounts();
        verify(redis).addPendingDelta(first, INDEX, 4L, RedisKeyConstant.VIEW_DELTA_TTL);
        verify(redis, never()).takePendingDelta(remaining, INDEX);
        verify(subject, never()).incrementViews(2L, 6L);

        task.syncInteractCounts();
        verify(redis, times(2)).takePendingDelta(first, INDEX);
        verify(redis).takePendingDelta(remaining, INDEX);
        verify(subject).incrementViews(2L, 6L);
        verify(redis, never()).removeInvalidMember(INDEX, first);
        verify(redis, never()).removeInvalidMember(INDEX, remaining);
    }

    @Test
    void invalidEntriesDoNotLetTheSetSelectAnArbitraryRedisKeyOrAForbiddenCounter() {
        var keys = Set.of("not-a-delta", "view:delta:comment:8", "view:delta:post:02", "view:delta:exam:-1");
        when(redis.sampleMembers(INDEX, 512)).thenReturn(keys);
        task.syncInteractCounts();
        verify(redis).sampleMembers(INDEX, 512);
        for (String key : keys) verify(redis).removeInvalidMember(INDEX, key);
        verifyNoMoreInteractions(redis);
        verifyNoInteractions(subjects);
    }
}
