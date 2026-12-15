package cn.jualn.miniapp.module.media.model;

/** A server-owned copy outside every client upload credential prefix. */
public record ProfileMediaSnapshot(String objectKey, String url) {}
