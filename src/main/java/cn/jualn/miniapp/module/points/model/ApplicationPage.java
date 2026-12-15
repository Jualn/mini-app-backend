package cn.jualn.miniapp.module.points.model;

import java.util.List;

public record ApplicationPage<T>(List<T> items,int page,int pageSize,long totalItems) {}
