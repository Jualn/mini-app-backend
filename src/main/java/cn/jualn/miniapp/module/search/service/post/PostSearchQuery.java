package cn.jualn.miniapp.module.search.service.post;

public record PostSearchQuery(String keyword, Long lastId, Integer pageSize) {}
