package cn.jualn.miniapp.module.search.web;

import cn.jualn.miniapp.common.enums.TargetType;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class SearchTabCountResponse {

    private TargetType targetType;

    private Long count;
}
