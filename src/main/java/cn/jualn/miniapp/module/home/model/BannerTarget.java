package cn.jualn.miniapp.module.home.model;

/** A reference, not evidence that a card is still eligible or visible. */
public record BannerTarget(Type type, long id) {
    public enum Type { ARTICLE, ACTIVITY }
}
