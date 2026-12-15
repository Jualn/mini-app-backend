package cn.jualn.miniapp.module.setting;

import cn.jualn.miniapp.module.setting.bo.UserSettingBO;
import cn.jualn.miniapp.module.setting.converter.SettingConverter;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import static org.junit.jupiter.api.Assertions.*;

class SettingMappingTest {
    @Test void historicalFlagsPreserveThreeStatesAndNeverOverwritePrivacyOrIdentity() {
        var mapping = Mappers.getMapper(SettingConverter.class);
        var settings = UserSettingBO.builder().notifyComment(true).notifyReply(false).notifyLike(null)
                .notifyActivityRemind(true).notifyExamRemind(false).notifySystem(null).notifyAuditResult(true).build();
        var row = mapping.toEntity(settings);
        assertNull(row.getUserId());
        assertNull(row.getPrivacyShowLikes());
        assertNull(row.getPrivacyAllowFollow());
        assertNull(row.getPrivacyAllowMessage());
        assertNull(row.getUpdatedAt());
        assertEquals(settings, mapping.toBO(row));
    }
}
