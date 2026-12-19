package cn.jualn.miniapp.module.interact.service.count;

import cn.jualn.miniapp.config.RedisConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisPendingDeltas;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.support.ProjectTestResources;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

/** Real Redis scripts and production serializers under the managed per-run, ACL-restricted key prefix only. */
@EnabledIfSystemProperty(named = "redis.it", matches = "true")
class PendingDeltaRedisTest {
    @Test
    void oldAndNewMembersHaveIdenticalEncodingAndOnlyOneScannerCanTakeAnIncrement() throws Exception {
        String prefix = ProjectTestResources.redisKeyPrefix() + UUID.randomUUID() + ":";
        String index = prefix + "view:dirty:set";
        String key = prefix + "view:delta:activity:8";
        String other = prefix + "view:delta:exam:9";
        var ttl = Duration.ofMinutes(5);
        var factory = ProjectTestResources.redis();
        try {
            var template = new RedisConfig().redisTemplate(factory);
            var redis = new RedisService(template);
            var deltas = new RedisPendingDeltas(template);
            var threads = Executors.newFixedThreadPool(2);
            try {
                // Historical writer used a raw counter and a JSON-serialized set member.
                assertEquals(2L, redis.incrementByAndRefresh(key, 2L, ttl));
                assertEquals(1L, redis.sAdd(index, key));
                assertTrue(deltas.addPendingDelta(key, index, 1L, ttl));
                assertTrue(template.getExpire(key, TimeUnit.MILLISECONDS) > 0);
                assertEquals(Set.of(key), deltas.sampleMembers(index, 2));
                assertEquals(1L, template.opsForSet().size(index));

                var start = new CyclicBarrier(2);
                Callable<Long> take = () -> {
                    start.await(5, TimeUnit.SECONDS);
                    return deltas.takePendingDelta(key, index);
                };
                var first = threads.submit(take);
                var second = threads.submit(take);
                assertEquals(Set.of(0L, 3L), Set.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)));
                assertFalse(template.hasKey(index));

                // A new write racing the DB part of the old scan survives. Restoring the old claim is additive.
                assertTrue(deltas.addPendingDelta(key, index, 1L, ttl));
                assertTrue(deltas.addPendingDelta(key, index, 3L, ttl));
                assertTrue(deltas.addPendingDelta(other, index, 6L, ttl));
                assertEquals(1, deltas.sampleMembers(index, 1).size());
                assertEquals(Set.of(key, other), deltas.sampleMembers(index, 2));
                assertEquals(4L, deltas.takePendingDelta(key, index));
                template.delete(other); // A delta can expire while its marker survives.
                assertEquals(0L, deltas.takePendingDelta(other, index));
                assertFalse(template.hasKey(index));

                // An invalid value must not be consumed, nor authorize a DB update.
                template.opsForValue().set(key, "broken", ttl);
                assertEquals(1L, redis.sAdd(index, key));
                assertNull(deltas.takePendingDelta(key, index));
                assertEquals(Set.of(key), deltas.sampleMembers(index, 2));
                assertEquals("broken", template.opsForValue().get(key));
            } finally {
                threads.shutdownNow();
                threads.awaitTermination(5, TimeUnit.SECONDS);
                template.delete(List.of(key, other, index));
            }
        } finally {
            factory.destroy();
        }
    }
}
