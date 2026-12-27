package cn.jualn.miniapp.module.activity.model;

import java.util.Map;
import java.util.Set;

/** Authorized Activity listing scope by participation category. */
public record ActivityAdminScope(boolean platform, Map<String, Set<String>> organizations) {
    /** A requested organization/category narrows existing rights; an empty authorized set represents all organizations. */
    public ActivityAdminScope restrict(String ownerOrganizationId, String category) {
        if (ownerOrganizationId == null && category == null) return this;
        var selected = new java.util.LinkedHashMap<String, Set<String>>();
        organizations.forEach((kind, units) -> {
            if (category != null && !category.equals(kind)) return;
            if (ownerOrganizationId == null) selected.put(kind, units);
            else if (units.isEmpty() || units.contains(ownerOrganizationId))
                selected.put(kind, Set.of(ownerOrganizationId));
        });
        // No matching authorization means no rows, not an unrestricted category.
        return new ActivityAdminScope(false, Map.copyOf(selected));
    }
}
