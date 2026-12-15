package cn.jualn.miniapp.module.search.web;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class PostSearchRequest {

    @NotBlank(message = "keyword 不能为空")
    private String keyword;    // 必填

    private Long lastId;     // 游标

    private Integer pageSize;
}
