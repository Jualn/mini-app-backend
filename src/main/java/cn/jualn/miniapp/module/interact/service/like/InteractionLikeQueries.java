package cn.jualn.miniapp.module.interact.service.like;

import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.module.interact.service.access.InteractionAccess;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.interact.entity.LikeRecord;
import cn.jualn.miniapp.module.interact.mapper.LikeRecordMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/** 当前用户点赞状态与可见点赞历史，不拥有互动写用例。 */
@Service
@RequiredArgsConstructor
public class InteractionLikeQueries {
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;
    private final LikeRecordMapper likeRecordMapper;
    private final InteractionAccess access;

    /** 仅供 Post 组装已确认有权查看的个人详情；不解析主体，不授予读取资格。 */
    public boolean ownPostLike(long id) {
        long actor = access.requireLogin();
        access.assertLikeAllowed(TargetType.POST);
        return hasLike(actor, TargetType.POST, id);
    }

    private boolean hasLike(Long userId, TargetType type, Long targetId) {
        return likeRecordMapper.exists(new LambdaQueryWrapper<LikeRecord>()
                .eq(LikeRecord::getUserId, userId)
                .eq(LikeRecord::getTargetType, type.getCode())
                .eq(LikeRecord::getTargetId, targetId));
    }

    /** 资格按当前主体检查；正、负缓存均不能覆盖已经提交的关系。 */
    public boolean isLiked(TargetType targetType, Long targetId) {
        Long userId = access.requireLogin();
        access.assertLikeAllowed(targetType);
        access.guardPublic(targetType, targetId, false);
        return hasLike(userId, targetType, targetId);
    }

    public List<LikeHistoryEntry> pageUserLikes(UserLikeQuery query) {
        UserLikeQuery actualQuery = query == null ? new UserLikeQuery() : query;
        Long actorId = access.requireLogin();
        if (actualQuery.getUserId() != null && !actorId.equals(actualQuery.getUserId())) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        actualQuery.setUserId(actorId);
        int pageSize = normalizePageSize(actualQuery.getPageSize());

        List<LikeHistoryEntry> result = new ArrayList<>();
        Long cursor = actualQuery.getLastId();
        // Scan owned history until a public page is filled; hidden records must not
        // truncate access to older legitimate likes, nor be physically deleted.
        while (result.size() < pageSize) {
            var window = historyWindow(actorId, actualQuery.getTargetType(), cursor, pageSize);
            List<LikeRecord> chunk = likeRecordMapper.selectList(window);
            if (chunk.isEmpty()) break;
            if (chunk.stream().allMatch(row -> Objects.equals(row.getTargetType(), TargetType.POST.getCode()))) {
                collectPosts(chunk, result, pageSize);
            } else {
                for (LikeRecord record : chunk) {
                    if (publicLikeRecord(record)) result.add(historyEntry(record));
                    if (result.size() == pageSize) return result;
                }
            }
            cursor = chunk.get(chunk.size() - 1).getId();
            if (chunk.size() < pageSize) break;
        }
        return result;
    }

    private void collectPosts(List<LikeRecord> chunk, List<LikeHistoryEntry> result, int pageSize) {
        // 部分页只校验还能装入的窗口，避免尾部无关帖子影响本页返回或改变游标。
        int start = 0;
        while (start < chunk.size() && result.size() < pageSize) {
            int end = Math.min(chunk.size(), start + pageSize - result.size());
            var window = chunk.subList(start, end);
            var visible = access.visiblePostHistory(window.stream().map(LikeRecord::getTargetId).distinct().toList());
            for (LikeRecord record : window) {
                if (visible.contains(record.getTargetId())) result.add(historyEntry(record));
            }
            start = end;
        }
    }

    private LikeHistoryEntry historyEntry(LikeRecord record) {
        return LikeHistoryEntry.builder().id(record.getId()).targetId(record.getTargetId()).build();
    }

    private int normalizePageSize(Integer pageSize) {
        int actualPageSize = pageSize == null ? DEFAULT_PAGE_SIZE : pageSize;
        if (actualPageSize < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(actualPageSize, MAX_PAGE_SIZE);
    }

    private boolean publicLikeRecord(LikeRecord record) {
        if (record.getTargetType() == null) return false;
        var type = TargetType.fromCode(record.getTargetType());
        if (!access.supportsLike(type)) return false;
        try {
            access.guardPublic(type, record.getTargetId(), false);
            return true;
        } catch (ContractProblemException rejected) {
            if (rejected.getStatus() == HttpStatus.NOT_FOUND) return false;
            throw rejected;
        }
    }

    private LambdaQueryWrapper<LikeRecord> historyWindow(Long actorId, TargetType type, Long cursor, int pageSize) {
        Integer targetType = type != null ? type.getCode() : null;
        return new LambdaQueryWrapper<LikeRecord>()
                .select(LikeRecord::getId, LikeRecord::getTargetId, LikeRecord::getTargetType)
                .eq(targetType != null, LikeRecord::getTargetType, targetType)
                .eq(LikeRecord::getUserId, actorId)
                .lt(cursor != null, LikeRecord::getId, cursor)
                .orderByDesc(LikeRecord::getId)
                .last("LIMIT " + pageSize);
    }
}
