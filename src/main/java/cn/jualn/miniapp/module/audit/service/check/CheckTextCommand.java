package cn.jualn.miniapp.module.audit.service.check;

import cn.jualn.miniapp.module.audit.model.AuditScene;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文本审核业务对象。
 *
 * <p>用于从控制器请求或队列消息到业务层的数据转换，包含审核所需的目标信息和文本内容。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CheckTextCommand {

    /**
     * 空状态的审核日志 ID 用于更新审核日志中的结果
     */
    private Long auditLogId;

    /**
     * 审核目标场景值，用于区分审核类型
     */
    private AuditScene auditScene;

    /**
     * 审核目标内容 ID。
     */
    private Long targetId;

    /**
     * 待审核文本内容。
     */
    private String content;

    /**
     * 微信审核场景值：1-资料；2-评论；3-论坛；4-社交日志。
     */
    private Integer scene;

    /**
     * 小程序用户 openid，需要在两小时内访问过小程序。
     */
    private String openid;

}
