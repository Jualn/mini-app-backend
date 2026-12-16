package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import java.util.List;
import java.util.stream.Stream;

/** One authorization decision bounds both the query and the summary. Filters never grant access. */
record ContentPageScope(boolean growth, List<String> namespaces, List<String> organizations) {
    static ContentPageScope resolve(ContentPageQuery query, Decision decision, GrowthRecordAccess access) {
        if (GrowthRecordAccess.growthFilter(query.getGrowthType(), query.getGrowthOrganizationId())) {
            var organizations = access.organizations(decision, "POST_MODERATE", "content:read");
            if (organizations.isEmpty() || query.getGrowthOrganizationId() != null
                    && !organizations.contains(query.getGrowthOrganizationId())) {
                throw GrowthProblems.missing();
            }
            return new ContentPageScope(true, List.of("POST"), organizations);
        }

        var namespaces = Stream.concat(decision.grants().stream().map(grant -> grant.namespace()),
                        decision.ownerCapabilities().stream().map(capability -> capability.namespace()))
                .distinct()
                .filter(namespace -> !"ARTICLE".equals(namespace) && decision.allows("content:read", namespace))
                .toList();
        if (namespaces.isEmpty() || "post".equals(query.getType()) && !namespaces.contains("POST")) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        return new ContentPageScope(false, namespaces, List.of());
    }

    // Resolve every comment back to its real parent, not the requested namespace.
    void checkTarget(GrowthManagementTargets.Resolved resolved) {
        if (resolved == null || !namespaces.contains(resolved.target().namespace())) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        var link = resolved.growth();
        if (growth != (link != null) || link != null && !organizations.contains(link.organizationId())) {
            throw GrowthProblems.missing();
        }
    }
}
