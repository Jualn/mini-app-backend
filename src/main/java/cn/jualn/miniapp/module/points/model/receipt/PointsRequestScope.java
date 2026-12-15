package cn.jualn.miniapp.module.points.model.receipt;

public record PointsRequestScope(long actor,String session,String operation,long target,String key) {}
