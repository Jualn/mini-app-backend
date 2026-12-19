package cn.jualn.miniapp.infrastructure.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.RedisStringCommands;
import org.springframework.data.redis.core.*;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Redis 基础设施封装。
 *
 * <p>普通缓存使用本类，近似计数增量由 {@link RedisPendingDeltas} 维护。</p>
 *
 * <h2>读取方法选择原则</h2>
 * <pre>
 *   getString(key)         → 存的是纯字符串时用，如 "1"、"__NULL__"、access_token。
 *                            注意：存的是对象却调 getString，只会得到 null，不会报错。
 *
 *   get(key, Class)        → 读取带类型信息的缓存对象。
 *                            底层由 Jackson 反序列化，类型必须与写入时一致。
 *                            返回 null 表示未命中或类型不匹配，业务层统一走 DB 兜底。
 *
 *   getLong(key)           → 存的是计数器（点赞数、浏览量、未读数）时用。
 *                            Redis 的 INCR/DECR 结果在 Java 侧是 Long，用此方法避免强转。
 * </pre>
 *
 * <h2>NULL 占位符约定</h2>
 * <pre>
 *   防缓存穿透：查 DB 为 null 时，写入 NULL_VALUE 占位，TTL 建议 30s。
 *   读取后用 isNullPlaceholder(value) 判断，命中则直接抛 NOT_FOUND，不穿透 DB。
 * </pre>
 *
 * <h2>各数据结构对应业务</h2>
 * <pre>
 *   String  → 缓存（用户信息、内容详情、Token、状态标记、计数器）
 *   ZSet    → 排名与容量控制
 * </pre>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisService {
    private final RedisFailureLog failures = new RedisFailureLog(log);

    private final RedisTemplate<String, Object> redisTemplate;

    /**
     * 缓存穿透占位符，表示"已查过 DB，确认不存在"，区别于 key 不存在（未查过）。
     */
    public static final String NULL_VALUE = "__NULL__";

    // ─────────────────────────────────────────────────────────────────────────
    // String 操作
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 写入缓存（永久，无 TTL）。
     *
     * <p>仅用于计数器（likeCount、viewCount、userUnreadCount）和持久队列，
     * 其他场景必须指定 TTL，避免内存无限增长。</p>
     */
    public void set(String key, Object value) {
        try {
            redisTemplate.opsForValue().set(key, value);
        } catch (Exception e) {
            failures.recordFailure("set", e);
        }
    }

    /**
     * 写入缓存（指定 TTL）。
     *
     * <p>timeout 为 null / zero / negative 时退化为永久写入，并记录 warn 日志，
     * 便于排查意外的永久 key。</p>
     */
    public void set(String key, Object value, Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            log.warn("[Redis] set 调用未指定有效 TTL，将永久写入，请确认是否符合预期");
            set(key, value);
            return;
        }
        try {
            redisTemplate.opsForValue().set(key, value, timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            failures.recordFailure("set", e);
        }
    }

    /**
     * 读取纯字符串缓存。
     *
     * <p><b>适用场景</b>：存入时是字符串，如 access_token、点赞状态标记 "1"、
     * 占位符 "__NULL__"、微信 openid 等。</p>
     *
     * <p><b>不适用</b>：存入的是 VO/DTO 对象，此时应使用 {@link #get(String, Class)}。
     * 本方法对非 String 类型一律返回 null，不做 toString 转换，避免返回无意义字符串。</p>
     *
     * @return 字符串值；key 不存在、类型不是 String、Redis 异常均返回 null
     */
    public String getString(String key) {
        Object value = getRaw(key);
        if (value instanceof String str) {
            return str;
        }
        // 存的是对象却调了 getString，属于使用错误，记录 warn 方便排查
        if (value != null) {
            log.warn("[Redis] getString 类型不匹配，actualType={}", value.getClass().getName());
        }
        return null;
    }

    /**
     * 读取结构化对象缓存。
     *
     * <p><b>适用场景</b>：存入时是 VO/DTO，如 PostDetailVO、UserSettingVO、UserSimpleVO。</p>
     *
     * <p>底层依赖 Jackson 反序列化，写入与读取的 Class 必须一致，
     * 字段增减需注意兼容性（建议给新字段加默认值）。</p>
     *
     * @param clazz 期望的目标类型
     * @return 反序列化后的对象；未命中或类型不匹配返回 null，业务层统一走 DB 兜底
     */
    public <T> T get(String key, Class<T> clazz) {
        Object value = getRaw(key);
        if (value == null) {
            return null;
        }
        if (clazz.isInstance(value)) {
            return clazz.cast(value);
        }
        log.warn("[Redis] get 类型不匹配，expected={}, actual={}",
                clazz.getName(), value.getClass().getName());
        return null;
    }

    /**
     * 读取原始对象缓存。
     *
     * <p>用于需要自行判断缓存值类型（如对象或 NULL 占位符）的场景。</p>
     */
    public Object get(String key) {
        return getRaw(key);
    }

    /**
     * 读取计数器值。
     *
     * @return 计数值；key 不存在或 Redis 异常返回 null，业务层从 DB 冗余字段兜底
     */
    public Long getLong(String key) {
        Object value = getRaw(key);
        return toLong(key, value);
    }

    /**
     * 批量获取对象缓存（multiGet）。
     *
     * <p>一次网络往返获取多个 key 的值，适合列表场景下批量加载关联数据，
     * 如帖子列表的作者信息、评论列表的用户头像等。</p>
     *
     * <p>返回 Map 的 value 为 null 表示该 key 未命中，调用方需对未命中的 key
     * 回源 DB 并调用 {@link #set} 或 {@link #multiSet} 回写缓存。</p>
     *
     * @param keys  key 列表，顺序与返回 Map 的 key 对应
     * @param clazz 期望的值类型
     * @return key → 值的 Map；Redis 异常时返回空 Map，由调用方全量走 DB 兜底
     */
    public <T> Map<String, T> multiGet(List<String> keys, Class<T> clazz) {
        if (keys == null || keys.isEmpty()) return Map.of();
        try {
            List<Object> values = redisTemplate.opsForValue().multiGet(keys);
            Map<String, T> result = new LinkedHashMap<>(keys.size());
            if (values == null) return result;

            for (int i = 0; i < keys.size(); i++) {
                Object val = values.get(i);
                if (clazz.isInstance(val)) {
                    result.put(keys.get(i), clazz.cast(val));
                } else {
                    result.put(keys.get(i), null); // 未命中或类型不匹配，标记 null
                    if (val != null) {
                        log.warn("[Redis] multiGet 类型不匹配，expected={}, actual={}",
                                clazz.getName(), val.getClass().getName());
                    }
                }
            }
            return result;
        } catch (Exception e) {
            failures.recordFailure("multiGet", e);
            return Map.of(); // 全量降级，调用方走 DB
        }
    }

    /**
     * 批量读取 Long 计数器。
     *
     * <p>Redis 计数器在 Java 侧可能被反序列化为 Integer / Long / String，
     * 本方法统一转换为 Long，避免 multiGet(Long.class) 因类型严格匹配产生误报。</p>
     *
     * @param keys Redis key 列表
     * @return key → Long；key 不存在、类型不合法或 Redis 异常时 value 为 null
     */
    public Map<String, Long> multiGetLong(List<String> keys) {
        if (keys == null || keys.isEmpty()) return Map.of();

        try {
            List<Object> values = redisTemplate.opsForValue().multiGet(keys);
            Map<String, Long> result = new LinkedHashMap<>(keys.size());
            if (values == null) return result;

            for (int i = 0; i < keys.size(); i++) {
                result.put(keys.get(i), toLong(keys.get(i), values.get(i)));
            }

            return result;
        } catch (Exception e) {
            failures.recordFailure("multiGetLong", e);
            return Map.of();
        }
    }

    /**
     * 批量写入缓存（pipeline，单次网络往返）。
     *
     * <p>配合 {@link #multiGet} 使用，将 DB 回源结果批量回写缓存，
     * 比循环调用 {@link #set} 减少网络往返次数。</p>
     *
     * @param entries key → 值的 Map
     * @param timeout TTL（所有 key 使用相同 TTL）
     */
    public void multiSet(Map<String, Object> entries, Duration timeout) {
        if (entries == null || entries.isEmpty()) return;

        try {
            // 1. 提前获取序列化器并显式强转，解决 capture of ? 的泛型报错，同时提升循环内性能
            RedisSerializer<String> keySerializer = redisTemplate.getStringSerializer();
            @SuppressWarnings("unchecked")
            RedisSerializer<Object> valueSerializer = (RedisSerializer<Object>) redisTemplate.getValueSerializer();

            redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                entries.forEach((key, value) -> {
                    try {
                        byte[] rawKey = keySerializer.serialize(key);
                        byte[] rawValue = valueSerializer.serialize(value);

                        if (rawKey != null && rawValue != null) {
                            if (timeout == null) {
                                // 永久写入
                                connection.stringCommands().set(rawKey, rawValue);
                            } else {
                                connection.stringCommands().set(
                                        rawKey,
                                        rawValue,
                                        Expiration.from(timeout),
                                        RedisStringCommands.SetOption.upsert()
                                );
                            }
                        }
                    } catch (Exception e) {
                        log.warn("[Redis] mset pipeline 单条序列化失败", e);
                    }
                });
                return null; // pipeline 模式下 callback 必须返回 null
            });
        } catch (Exception e) {
            failures.recordFailure("multiSet", e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // NULL 占位符
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 判断缓存值是否为 NULL 占位符。
     *
     * <p>用于防缓存穿透：先取原始值，再判断是否为占位符，命中则直接抛 NOT_FOUND。</p>
     *
     * <pre>{@code
     * String raw = redisService.getString(key);
     * if (redisService.isNullPlaceholder(raw)) throw new BizException(NOT_FOUND);
     * }</pre>
     */
    public boolean isNullPlaceholder(Object value) {
        return NULL_VALUE.equals(value);
    }

    /**
     * 写入 NULL 占位符（防缓存穿透）。
     *
     * <p>DB 查询结果为 null 时调用，TTL 建议 30s，不宜过长，
     * 否则真实数据发布后仍会命中占位符。</p>
     *
     * <p>适用 key：postDetail、activityDetail、examDetail、targetExists。</p>
     */
    public void setNullPlaceholder(String key, Duration timeout) {
        set(key, NULL_VALUE, timeout);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 计数器操作
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 计数器 +1。
     *
     * <p>适用：点赞数、浏览量、未读通知数的递增。</p>
     *
     * @return 递增后的值；Redis 异常返回 null
     */
    public Long increment(String key) {
        return increment(key, 1);
    }

    /**
     * 计数器按指定步长增减。
     *
     * <p>delta 为负数时等效于 decrement。</p>
     *
     * @return 操作后的值；Redis 异常返回 null
     */
    public Long increment(String key, long delta) {
        try {
            return redisTemplate.opsForValue().increment(key, delta);
        } catch (Exception e) {
            failures.recordFailure("increment", e);
            return null;
        }
    }

    /**
     * 计数器按指定步长增减，同时刷新 TTL。
     *
     * <p>只更新独立计数器。需要同时登记待处理增量时使用 addPendingDelta。</p>
     *
     * @param key   计数器 key
     * @param delta 增量，可正可负
     * @param ttl   过期时间
     * @return 操作后的值；Redis 异常返回 null
     */
    public Long incrementByAndRefresh(String key, long delta, Duration ttl) {
        if (!StringUtils.hasText(key) || ttl == null || ttl.isZero() || ttl.isNegative()) {
            log.warn("[Redis] incrementByAndRefresh 参数非法，delta={}", delta);
            return null;
        }

        try {
            List<Object> results = redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                byte[] rawKey = redisTemplate.getStringSerializer().serialize(key);
                if (rawKey != null) {
                    connection.stringCommands().incrBy(rawKey, delta);
                    connection.keyCommands().expire(rawKey, ttl.getSeconds());
                }
                return null;
            });

            return !results.isEmpty() ? (Long) results.get(0) : null;
        } catch (Exception e) {
            failures.recordFailure("incrementByAndRefresh", e);
            return null;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 通用 key 操作
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 删除缓存。
     *
     * <p>写后删（Cache-Aside）的标准步骤：先更新 DB，再调本方法删缓存，
     * 让下次读时重建，避免写-写并发导致缓存与 DB 不一致。</p>
     *
     * @return true 表示成功删除；key 不存在或异常返回 false
     */
    public boolean delete(String key) {
        if (!StringUtils.hasText(key)) {
            return false;
        }
        try {
            return redisTemplate.delete(key);
        } catch (Exception e) {
            failures.recordFailure("delete", e);
            return false;
        }
    }

    /**
     * 仅当 key 不存在时写入（原子操作），常用于分布式锁。
     *
     * <p>典型用法：点赞防并发重复提交。</p>
     *
     * <pre>{@code
     * boolean locked = redisService.setIfAbsent(lockKey, "1", LIKE_COUNT_LOCK_TTL);
     * if (!locked) throw new BizException("操作频繁，请稍后再试");
     * try {
     *     // 业务逻辑
     * } finally {
     *     redisService.delete(lockKey);
     * }
     * }</pre>
     *
     * @return true 表示抢锁成功；false 表示 key 已存在（锁被持有）或异常
     */
    public boolean setIfAbsent(String key, Object value, Duration timeout) {
        if (!StringUtils.hasText(key) || timeout == null || timeout.isZero() || timeout.isNegative()) {
            log.warn("[Redis] setIfAbsent 参数非法");
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(key, value, timeout));
        } catch (Exception e) {
            failures.recordFailure("setIfAbsent", e);
            return false;
        }
    }

    /**
     * 为已存在的 key 设置过期时间。
     *
     * <p>仅在"先写永久 key，后续再补 TTL"的场景下使用。
     * 通常应在 {@link #set(String, Object, Duration)} 时一并指定 TTL，避免调用本方法。</p>
     */
    public boolean expire(String key, Duration timeout) {
        if (!StringUtils.hasText(key) || timeout == null || timeout.isZero() || timeout.isNegative()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.expire(key, timeout));
        } catch (Exception e) {
            failures.recordFailure("expire", e);
            return false;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ZSet 通用操作
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 为 ZSet 成员增加分数。
     *
     * <p>用于搜索热词这类场景：每次命中就把对应关键词的 score +1，
     * 由 ZSet 自身承担排名维护。</p>
     *
     * @param key   有序集合 key
     * @param member 成员标识
     * @param delta 增量，通常传 1
     * @return 更新后的 score；异常返回 null
     */
    public Double zIncrementScore(String key, String member, double delta) {
        try {
            return redisTemplate.opsForZSet().incrementScore(key, member, delta);
        } catch (Exception e) {
            failures.recordFailure("zIncrementScore", e);
            return null;
        }
    }

    /**
     * 移除有序集合指定下标范围的元素（按排名从小到大）。
     *
     * <p>配合 zIncrementScore 做 ZSet 瘦身，写入后调一次保留 Top N：</p>
     *
     * <pre>{@code
     * redisService.zRemoveRange(SEARCH_HOT_ZSET, 0, -101); // 只保留 Top 100
     * }</pre>
     *
     * @param start 起始下标（0 为最低分）
     * @param end   结束下标（-1 为最高分，-101 表示第 101 名往后全删）
     * @return 实际移除的数量；异常返回 0
     */
    public long zRemoveRange(String key, long start, long end) {
        try {
            Long removed = redisTemplate.opsForZSet().removeRange(key, start, end);
            return removed != null ? removed : 0L;
        } catch (Exception e) {
            failures.recordFailure("zRemoveRange", e);
            return 0L;
        }
    }

    // Set 操作
    // ─────────────────────────────────────────────────────────────────────────

    /** 添加集合成员。单独的 SADD 不保证与之前写入的原子性。 */
    public long sAdd(String key, String... members) {
        if (!StringUtils.hasText(key) || members == null || members.length == 0) {
            return 0L;
        }
        try {
            Long added = redisTemplate.opsForSet().add(key, (Object[]) members);
            return added != null ? added : 0L;
        } catch (Exception e) {
            failures.recordFailure("sAdd", e);
            return 0L;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 内部方法
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 读取原始缓存值，不做类型转换。
     *
     * <p>所有 get 类方法的底层，统一收口异常处理与日志。</p>
     */
    private Object getRaw(String key) {
        try {
            return redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            failures.recordFailure("get", e);
            return null;
        }
    }

    /** Best-effort projection write with an observable result; failure never replaces the durable source. */
    public boolean setCacheProjection(String key, Object value, Duration timeout) {
        if (!StringUtils.hasText(key) || timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("cache projection requires key and positive TTL");
        }
        try {
            redisTemplate.opsForValue().set(key, value, timeout);
            return true;
        } catch (RuntimeException failure) {
            failures.recordFailure("setCacheProjection", failure);
            return false;
        }
    }

    /**
     * 写入不可降级的一次性协调状态。失败直接抛出，调用方不得继续返回可用链接或执行外部流程。
     */
    public void setRequired(String key, Object value, Duration timeout) {
        if (!StringUtils.hasText(key) || value == null || timeout == null
                || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("required Redis state needs key, value and positive TTL");
        }
        try {
            redisTemplate.opsForValue().set(key, value, timeout);
        } catch (Exception e) {
            failures.recordFailure("setRequired", e);
            throw new IllegalStateException("required Redis state write failed", e);
        }
    }

    /**
     * 原子读取并删除一次性字符串状态。Redis 异常与 key 不存在都返回 {@code null}，
     * 调用方必须按“未取得有效状态”拒绝继续，不能降级为允许。
     */
    public String getAndDeleteString(String key) {
        if (!StringUtils.hasText(key)) {
            return null;
        }
        try {
            Object value = redisTemplate.opsForValue().getAndDelete(key);
            return value instanceof String text ? text : null;
        } catch (Exception e) {
            failures.recordFailure("getAndDeleteString", e);
            return null;
        }
    }

    /** 仅当 value 仍属于当前 owner 时删除 key，避免过期后误删新 owner 的 claim。 */
    public boolean deleteIfValueMatches(String key, String expectedValue) {
        if (!StringUtils.hasText(key) || expectedValue == null) {
            return false;
        }
        try {
            DefaultRedisScript<Long> script = new DefaultRedisScript<>(
                    "if redis.call('get', KEYS[1]) == ARGV[1] then " +
                            "return redis.call('del', KEYS[1]) else return 0 end",
                    Long.class);
            Long deleted = redisTemplate.execute(script, List.of(key), expectedValue);
            return Long.valueOf(1L).equals(deleted);
        } catch (Exception e) {
            failures.recordFailure("deleteIfValueMatches", e);
            return false;
        }
    }

    private Long toLong(String key, Object value) {
        if (value instanceof Long l) {
            return l;
        }
        if (value instanceof Integer i) {
            return i.longValue();
        }
        if (value instanceof String s) {
            try {
                return Long.parseLong(s);
            } catch (NumberFormatException ignore) {
                // fall through
            }
        }
        if (value != null) {
            log.warn("[Redis] toLong 类型不匹配，actualType={}", value.getClass().getName());
        }
        return null;
    }
}
