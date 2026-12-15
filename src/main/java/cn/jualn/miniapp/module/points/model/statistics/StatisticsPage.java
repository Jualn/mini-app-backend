package cn.jualn.miniapp.module.points.model.statistics;

import java.time.LocalDateTime;
import java.util.List;

public record StatisticsPage<T>(List<T> items,int page,int pageSize,long totalItems,String membershipBasis,LocalDateTime evaluatedAt) {}
