package cn.jualn.miniapp.module.post.model;

public record VersionedPostValue<T>(T value, String etag) {
}
