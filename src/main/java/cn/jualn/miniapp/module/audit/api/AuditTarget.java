package cn.jualn.miniapp.module.audit.api;

import cn.jualn.miniapp.module.audit.model.AuditScene;
import java.lang.annotation.*;

/** Declares the scene handled by an AuditResultCallback in the completion registry. */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditTarget {
    AuditScene value();
}
