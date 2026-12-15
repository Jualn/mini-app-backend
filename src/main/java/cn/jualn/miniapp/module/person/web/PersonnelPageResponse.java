package cn.jualn.miniapp.module.person.web;

import cn.jualn.miniapp.module.person.model.PersonnelQueryModels;


import cn.jualn.miniapp.module.person.web.PersonCountSerializer;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;

public record PersonnelPageResponse<T>(List<T> items,int page,int pageSize,@JsonSerialize(using=PersonCountSerializer.class) long totalItems,Instant evaluatedAt) {
    public static <T,R> PersonnelPageResponse<R> from(PersonnelQueryModels.Page<T> b,Function<T,R> f) {return new PersonnelPageResponse<>(b.items().stream().map(f).toList(),b.page(),b.pageSize(),b.totalItems(),b.evaluatedAt());}
}
