package cn.jualn.miniapp.module.media.service.delivery;

/** Authorized immutable transport facts, without storage lifecycle or business entities. */
public record MediaContentResource(String objectKey,String contentType,long sizeBytes) {}
