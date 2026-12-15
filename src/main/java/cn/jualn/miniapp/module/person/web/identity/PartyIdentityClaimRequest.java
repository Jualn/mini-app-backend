package cn.jualn.miniapp.module.person.web.identity;

import cn.jualn.miniapp.module.person.api.PartyIdentityClaim;

/** HTTP shape decoded by the strict personnel request reader. */
public record PartyIdentityClaimRequest(String realName, String studentNumber) {
    public PartyIdentityClaim command() {
        return new PartyIdentityClaim(realName, studentNumber);
    }
}
