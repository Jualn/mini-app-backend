package cn.jualn.miniapp.module.search.web;

import cn.jualn.miniapp.common.enums.TargetType;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SearchPageRequest {

    @NotBlank(message = "keyword 不能为空")
    private String keyword;

    private TargetType targetType;

    private Long lastId;

    private LocalDateTime lastPublishedAt;

    private Integer pageSize;
}
