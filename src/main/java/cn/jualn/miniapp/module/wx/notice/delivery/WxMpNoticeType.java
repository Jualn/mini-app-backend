package cn.jualn.miniapp.module.wx.notice.delivery;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 旧服务号调用使用的模板键。保留兼容识别，不作为启用渠道或新模板配置的依据。
 */
@Getter
@AllArgsConstructor
public enum WxMpNoticeType {

    COMMENT_REPLY("comment_reply", "评论回复通知"),
    REPLY("reply", "回复通知"),
    LIKE("like", "点赞通知"),

    ACTIVITY_START("activity_start", "活动开始提醒"),
    ACTIVITY_APPLY("activity_apply", "活动报名通知"),

    EXAM_REMIND("exam_remind", "考试提醒"),
    AUDIT_RESULT("audit_result", "审核结果通知"),
    SYSTEM_NOTICE("system_notice", "系统通知");

    private final String key;
    private final String name;

    public static WxMpNoticeType fromKey(String key) {
        for (WxMpNoticeType type : values()) {
            if (type.key.equals(key)) {
                return type;
            }
        }
        throw new IllegalArgumentException("未知服务号通知类型：" + key);
    }
}