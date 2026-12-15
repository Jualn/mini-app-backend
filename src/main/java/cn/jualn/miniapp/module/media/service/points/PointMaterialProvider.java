package cn.jualn.miniapp.module.media.service.points;

import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Private retention adapter: validates actual bytes and applies the current kind-specific safety policy.
 */
public interface PointMaterialProvider {
    PointMaterial.Credentials credentials(String uploadId, List<String> keys, LocalDateTime expiresAt);

    void retainAndInspect(String source, String retained, long owner, PointMaterial.Declaration declaration);

    PointMaterial.Access access(String retained, LocalDateTime expiresAt);

    void delete(String key);
}
