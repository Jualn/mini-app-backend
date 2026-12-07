package cn.jualn.miniapp.third.wx.dto;

/** The provider's aggregate decision, independent of the business action it permits. */
public enum WxSafetyDecision {
    PASS, RISKY, REVIEW, UNKNOWN;

    public static WxSafetyDecision from(Integer code, String suggestion, boolean incompatibleDetail) {
        if (!Integer.valueOf(0).equals(code) || suggestion == null) return UNKNOWN;
        return switch (suggestion) {
            case "pass" -> incompatibleDetail ? UNKNOWN : PASS;
            case "risky", "reject" -> RISKY;
            case "review" -> REVIEW;
            default -> UNKNOWN;
        };
    }

    public static boolean conflictsWithPass(Integer code, String suggestion) {
        var decision = from(code, suggestion, false);
        return decision == RISKY || decision == REVIEW;
    }
}
