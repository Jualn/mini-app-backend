package cn.jualn.miniapp.module.user.service.profile;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.user.model.PublicUserProfile;
import cn.jualn.miniapp.module.user.model.UserBrief;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.function.Supplier;

/** Public display only; cached profiles never authorize a request. */
@Service
@RequiredArgsConstructor
public class PublicProfiles {
    private final UserProfileMapper userProfileMapper;
    private final RedisService redisService;

    /**
     * 获取公开展示的用户资料。
     */
    public PublicUserProfile getPublicProfile(Long userId) {
        if (userId == null) {
            throw ContractProblemException.badRequest("用户ID不能为空");
        }

        PublicUserProfile userProfile = loadCachedValue(
                RedisKeyConstant.userPublicProfile(userId),
                PublicUserProfile.class,
                RedisKeyConstant.USER_PUBLIC_PROFILE_TTL,
                () -> userProfileMapper.selectPublicProfileById(userId)
        );

        if (userProfile == null) {
            throw ContractProblemException.notFound("用户不存在");
        }
        return userProfile;
    }

    /**
     * 获取用户简版资料。
     */
    public UserBrief getSimpleInfo(Long userId) {
        if (userId == null) {
            throw ContractProblemException.badRequest("用户ID不能为空");
        }

        UserBrief brief = loadCachedValue(
                RedisKeyConstant.userSimpleProfile(userId),
                UserBrief.class,
                RedisKeyConstant.USER_SIMPLE_PROFILE_TTL,
                () -> userProfileMapper.selectBriefById(userId)
        );
        if (brief == null) {
            throw ContractProblemException.notFound("用户不存在");
        }
        return brief;
    }

    /**
     * 批量获取用户简要信息。
     *
     * <p>流程：
     * <ol>
     *   <li>multiGet 一次拿所有命中的缓存</li>
     *   <li>找出未命中的 userId，批量查 DB</li>
     *   <li>DB 结果 mset 批量回写缓存</li>
     *   <li>合并返回完整 Map</li>
     * </ol>
     *
     * @param userIds 用户 ID 集合（允许含重复，内部去重）
     * @return userId → UserBrief 的 Map；查不到的用户不在 Map 中
     */
    public Map<Long, UserBrief> batchGetSimple(Collection<Long> userIds) {
        return loadBriefs(userIds, userProfileMapper::selectSimpleBatch);
    }

    /** Same author lookup as getSimpleInfo, including inactive but non-deleted accounts. */
    public Map<Long, UserBrief> requireBriefs(Collection<Long> userIds) {
        if (userIds.stream().anyMatch(Objects::isNull)) throw ContractProblemException.badRequest("用户ID不能为空");
        var result = loadBriefs(userIds, userProfileMapper::selectBriefBatch);
        if (!result.keySet().containsAll(userIds)) throw ContractProblemException.notFound("用户不存在");
        return result;
    }

    private Map<Long, UserBrief> loadBriefs(Collection<Long> userIds,
            java.util.function.Function<List<Long>, List<UserBrief>> loader) {
        if (userIds == null || userIds.isEmpty()) return Map.of();

        // 去重
        List<Long> distinctIds = userIds.stream().distinct().toList();

        // 1. 构建 key 列表，multiGet 一次取缓存
        List<String> keys = distinctIds.stream()
                .map(RedisKeyConstant::userSimpleProfile)
                .toList();

        Map<String, UserBrief> cached = redisService.multiGet(keys, UserBrief.class);

        // 2. 找出未命中的 userId
        Map<Long, UserBrief> result = new HashMap<>(distinctIds.size());
        List<Long> missIds = new ArrayList<>();

        for (int i = 0; i < distinctIds.size(); i++) {
            Long userId = distinctIds.get(i);
            UserBrief brief = cached.get(keys.get(i));
            if (brief != null) {
                result.put(userId, brief); // 缓存命中
            } else {
                missIds.add(userId);    // 未命中，需查 DB
            }
        }

        // 3. 批量查 DB（IN 查询，一次搞定）
        if (!missIds.isEmpty()) {
            List<UserBrief> dbResults = loader.apply(missIds);

            // 4. 回写缓存 + 合并结果
            Map<String, Object> toCache = new HashMap<>(dbResults.size());
            for (UserBrief brief : dbResults) {
                result.put(brief.getId(), brief);
                toCache.put(RedisKeyConstant.userSimpleProfile(brief.getId()), brief);
            }
            if (!toCache.isEmpty()) {
                redisService.multiSet(toCache, RedisKeyConstant.USER_SIMPLE_PROFILE_TTL);
            }
        }

        return result;
    }

    private <T> T loadCachedValue(String key, Class<T> clazz, Duration ttl, Supplier<T> dbLoader) {
        // 读取缓存
        T cachedRaw = redisService.get(key, clazz);

        if (cachedRaw != null) {
            return cachedRaw;
        }

        // 读取数据库
        T dbValue = dbLoader.get();

        // 写入缓存
        redisService.set(key, dbValue, ttl);
        return dbValue;
    }
}
