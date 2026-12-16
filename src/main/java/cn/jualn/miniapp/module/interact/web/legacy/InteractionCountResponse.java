package cn.jualn.miniapp.module.interact.web.legacy;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;

/** 旧入口的点赞、分享、浏览均返回数字 count，而非字符串资源 ID。 */
public record InteractionCountResponse(@JsonSerialize(using = InteractionCountSerializer.class) Long count) {}
