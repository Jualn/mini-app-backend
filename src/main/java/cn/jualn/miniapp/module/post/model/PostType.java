package cn.jualn.miniapp.module.post.model;

/**
 * Stable business codes; ALL is only a query option.
 */
public enum PostType {
    NORMAL, MENTOR_QA;

    /** Both codes use community threads; ALL is only a filter. This is not a visibility decision. */
    public static boolean isCommunityCode(String code) {
        return java.util.Set.of(NORMAL.name(), MENTOR_QA.name()).contains(code);
    }
}
