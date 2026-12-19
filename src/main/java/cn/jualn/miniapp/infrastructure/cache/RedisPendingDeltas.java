package cn.jualn.miniapp.infrastructure.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 近似计数增量与待处理索引的原子登记、采样及领取。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisPendingDeltas {
    private final RedisTemplate<String, Object> redisTemplate;
    private final RedisFailureLog failures = new RedisFailureLog(log);

    // 近似增量与扫描索引。脚本只串行化同一 Redis 内的竞争，不跨 MySQL 保证提交。
    // 脚本依赖单实例或同槽；现有两类 key 不保证在 Redis Cluster 内同槽。
    // 集合成员沿用现有模板的值序列化；KEYS 是原始字符串，两个字节序列不可混用。
    private static final DefaultRedisScript<String> ADD_PENDING = new DefaultRedisScript<>("""
            redis.call('SADD', KEYS[2], ARGV[1])
            redis.call('INCRBY', KEYS[1], ARGV[2])
            redis.call('PEXPIRE', KEYS[1], ARGV[3])
            return 'OK'
            """, String.class);

    private static final DefaultRedisScript<String> TAKE_PENDING = new DefaultRedisScript<>("""
            if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 0 then return '0' end
            local value = redis.call('GET', KEYS[1])
            if value and (not string.match(value, '^%d+$') or #value > 19 or
                          (#value == 19 and value > '9223372036854775807')) then
                return redis.error_reply('Invalid pending counter')
            end
            redis.call('SREM', KEYS[2], ARGV[1])
            if not value then return '0' end
            redis.call('DEL', KEYS[1])
            return value
            """, String.class);

    /** Register first: a failed INCR may leave an empty marker, never a new unmarked increment. */
    public boolean addPendingDelta(String key, String index, long delta, Duration ttl) {
        if (delta <= 0 || ttl.toMillis() <= 0) throw new IllegalArgumentException("Positive delta and TTL required");
        try {
            return "OK".equals(redisTemplate.execute(ADD_PENDING, RedisSerializer.byteArray(),
                    redisTemplate.getStringSerializer(), List.of(key, index), setMember(key),
                    Long.toString(delta).getBytes(StandardCharsets.US_ASCII),
                    Long.toString(ttl.toMillis()).getBytes(StandardCharsets.US_ASCII)));
        } catch (RuntimeException failure) {
            failures.recordFailure("addPendingDelta", failure);
            return false;
        }
    }

    /** 0 means expired/already taken. Null means unknown outcome: don't delete again or issue a DB write. */
    public Long takePendingDelta(String key, String index) {
        try {
            String value = redisTemplate.execute(TAKE_PENDING, RedisSerializer.byteArray(),
                    redisTemplate.getStringSerializer(), List.of(key, index), setMember(key));
            return value == null ? null : Long.valueOf(value);
        } catch (RuntimeException failure) {
            failures.recordFailure("takePendingDelta", failure);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private byte[] setMember(String key) {
        var serializer = (RedisSerializer<Object>) redisTemplate.getValueSerializer();
        return Objects.requireNonNull(serializer.serialize(key));
    }

    /** Non-destructive sample. Multiple scanners may receive the same key; only the atomic take grants a delta. */
    public Set<String> sampleMembers(String index, int limit) {
        if (limit <= 0) throw new IllegalArgumentException("Positive sample size required");
        try {
            Set<Object> sample = redisTemplate.opsForSet().distinctRandomMembers(index, limit);
            if (sample == null || sample.isEmpty()) return Set.of();
            Set<String> result = new HashSet<>();
            for (Object member : sample) {
                if (member instanceof String key) result.add(key);
            }
            return result;
        } catch (RuntimeException failure) {
            failures.recordFailure("sampleMembers", failure);
            return Set.of();
        }
    }

    /**
     * 从集合中移除无效成员（SREM）。
     *
     * 不用于增量提交后的清理，提交期间可能已有新成员。
     *
     * @param key     集合 key
     * @param member 要移除的成员
     * @return 实际移除数量；异常返回 0
     */
    public long removeInvalidMember(String key, String member) {
        if (!StringUtils.hasText(key) || member == null) {
            return 0L;
        }

        try {
            Long removed = redisTemplate.opsForSet().remove(key, member);
            return removed != null ? removed : 0L;
        } catch (Exception e) {
            failures.recordFailure("sRemove", e);
            return 0L;
        }
    }
}
