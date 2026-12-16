package cn.jualn.miniapp.module.officialcontent.service.management;

import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentStatus;

/** The same duty witness is required during preparation and again in the write transaction. */
public enum OfficialPublicationAction {
    PUBLISH(OfficialContentStatus.PUBLISHED),
    UNPUBLISH(OfficialContentStatus.UNPUBLISHED);

    private final OfficialContentStatus desired;

    OfficialPublicationAction(OfficialContentStatus desired) {
        this.desired = desired;
    }

    String desiredStatus() {
        return desired.name();
    }

    void requireAuthorization(CurrentAuthorization authorization, long actor) {
        authorization.requireWork(actor, "OFFICIAL_CONTENT_PUBLISH", "OFFICIAL_CONTENT",
                this == PUBLISH ? new String[]{"official-content:read", "media:read", "official-content:publish"}
                        : new String[]{"official-content:unpublish"});
    }
}
