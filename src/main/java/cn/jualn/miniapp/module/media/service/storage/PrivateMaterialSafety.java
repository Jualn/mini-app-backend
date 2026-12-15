package cn.jualn.miniapp.module.media.service.storage;

import cn.jualn.miniapp.module.media.api.points.PointMaterial.Declaration;
import java.nio.file.Path;

/**
 * Applies the declared kind-specific policy to an immutable private snapshot; missing image verdict fails closed.
 */
public interface PrivateMaterialSafety {
    void requireSafe(long owner, String retained, Path snapshot, Declaration declaration);
}
