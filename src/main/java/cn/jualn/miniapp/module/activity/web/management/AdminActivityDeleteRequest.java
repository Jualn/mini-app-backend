package cn.jualn.miniapp.module.activity.web.management;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AdminActivityDeleteRequest {

    @NotBlank(message = "删除原因不能为空")
    @Size(max = 255, message = "删除原因不能超过255字")
    private String reason;
}
