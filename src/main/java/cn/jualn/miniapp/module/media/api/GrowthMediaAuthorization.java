package cn.jualn.miniapp.module.media.api;

import cn.jualn.miniapp.module.media.api.growth.GrowthMedia.Scope;

/** Owner callback for fresh candidate reads; Media never decides Person or organization eligibility. */
public interface GrowthMediaAuthorization {
    boolean candidate(Scope scope);
}
