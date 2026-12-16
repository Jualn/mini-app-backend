package cn.jualn.miniapp.module.person.model;

import java.util.List;

/** Fact directory and history pages have no separate personnel-workflow evaluation timestamp. */
public record PersonFactPage<T>(List<T> items, int page, int pageSize, long totalItems) {
    public PersonFactPage { items = List.copyOf(items); }
}
