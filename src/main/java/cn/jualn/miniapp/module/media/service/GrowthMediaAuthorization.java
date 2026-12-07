package cn.jualn.miniapp.module.media.service;

import cn.jualn.miniapp.module.media.bo.GrowthMediaBO.Scope;

/** Post owner authorizes growth media against current Person and organization facts. */
public interface GrowthMediaAuthorization {
    boolean candidate(Scope scope);
    boolean mobilePdfOwner(long postId, long actor);
}
