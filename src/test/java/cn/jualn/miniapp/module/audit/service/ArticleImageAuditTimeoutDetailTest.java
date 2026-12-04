package cn.jualn.miniapp.module.audit.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArticleImageAuditTimeoutDetailTest {
    @Test
    void distinguishesMissingAcceptanceFromWaitingForAResult() {
        assertEquals("图片审核等待超时：还有 3 张图片尚无微信受理记录，请稍后重试。",
                ArticleSafetyCheckService.imageTimeoutDetail(3, 3));
        assertEquals("图片审核等待超时：微信已受理，仍有 2 张图片未返回通过结果，请稍后再提交。",
                ArticleSafetyCheckService.imageTimeoutDetail(2, 0));
        assertEquals("图片审核等待超时：还有 3 张图片待通过，其中 1 张尚无微信受理记录。请稍后再提交。",
                ArticleSafetyCheckService.imageTimeoutDetail(3, 1));
    }
}
