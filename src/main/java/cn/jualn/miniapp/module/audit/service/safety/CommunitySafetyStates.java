package cn.jualn.miniapp.module.audit.service.safety;

import cn.jualn.miniapp.module.audit.mapper.ContentSafetyReviewMapper;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Author-facing state only, without management evidence or provider identifiers. */
@Service @RequiredArgsConstructor
public class CommunitySafetyStates {
    private final ContentSafetyReviewMapper reviews;
    public String current(int type,long id,Long revision,String fallback) {
        var r=reviews.latest(type,id);
        if(r==null || revision!=null && !revision.equals(r.getBusinessRevision()))return fallback;
        return state(r.getState(), fallback);
    }

    public record AuthorState(Long revision, String status) {
        public String resolve(Long expected, String fallback) {
            if (expected != null && !expected.equals(revision)) return fallback;
            return state(status, fallback);
        }
    }

    public Map<Long, AuthorState> latestStates(int type, List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        var result = new HashMap<Long, AuthorState>();
        for (var row : reviews.latestStates(type, ids)) {
            result.put(row.getTargetId(), new AuthorState(row.getBusinessRevision(), row.getState()));
        }
        return result;
    }

    private static String state(String value, String fallback) {
        return switch(value) {case "check-failed"->"CHECK_FAILED";case "pending"->"REVIEW_REQUIRED";case "rejected"->"REJECTED";case "approved"->"PASSED";default->fallback;};
    }
}
