package cn.jualn.miniapp.module.content.service.target;

import cn.jualn.miniapp.module.content.mapper.GrowthContentMapper;
import cn.jualn.miniapp.module.content.model.ManagementTarget;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems.SourceFailure;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord.Link;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GrowthManagementTargets {
    private final GrowthContentMapper mapper;
    private final GrowthRecordAccess access;
    public record Resolved(ManagementTarget target, Link growth) {}

    public Map<String, Resolved> locations(List<ManagementTarget.Reference> references) {
        if (references.isEmpty()) {
            return Map.of();
        }
        try {
            var result = new HashMap<String, Resolved>();
            for (var row : mapper.locations(references)) {
                if (row.namespace() == null) {
                    throw GrowthProblems.source(SourceFailure.TARGET_NAMESPACE_MISSING);
                }
                Link growth = null;
                if (row.postId() != null) {
                    if (row.organizationId() == null || row.personId() == null || row.recordType() == null) {
                        throw GrowthProblems.source(SourceFailure.TARGET_LINK_INCOMPLETE);
                    }
                    growth = new Link(row.postId(), row.personId(), row.organizationId(), row.recordType());
                }
                var target = new ManagementTarget(row.namespace(), new ManagementTarget.BusinessTarget(
                        growth == null ? "PLATFORM" : "ORGANIZATION", row.organizationId()));
                result.put(row.type() + ":" + row.id(), new Resolved(target, growth));
            }
            if (result.size() != references.stream().distinct().count()) {
                throw GrowthProblems.source(SourceFailure.TARGET_MISSING);
            }
            return Map.copyOf(result);
        } catch (DataAccessException failure) {
            throw GrowthProblems.source(SourceFailure.TARGET_LOOKUP, failure);
        }
    }

    public Resolved resolve(String type, long id) {
        return locations(List.of(new ManagementTarget.Reference(type, id))).get(type + ":" + id);
    }

    public Long root(String type, long id) {
        try {
            return mapper.root(type, id);
        } catch (DataAccessException failure) {
            throw GrowthProblems.source(SourceFailure.ROOT_LOOKUP, failure);
        }
    }

    /** False denotes an ordinary target; a missing grant or failed lookup must not fall back to platform access. */
    public boolean require(String type, long id, long actor, String duty, String... permissions) {
        var root = root(type, id);
        if (root == null) {
            return false;
        }
        access.requireAdmin(root, actor, duty, permissions);
        return true;
    }

    public Link link(String type, long id) {
        var root = root(type, id);
        return root == null ? null : access.link(root);
    }
}
