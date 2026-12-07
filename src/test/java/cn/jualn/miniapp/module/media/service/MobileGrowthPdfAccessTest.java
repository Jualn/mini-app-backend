package cn.jualn.miniapp.module.media.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.MobileWebRequest;
import cn.jualn.miniapp.module.media.bo.GrowthMediaBO.MobilePdfContent;
import cn.jualn.miniapp.module.media.mapper.GrowthMediaMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class MobileGrowthPdfAccessTest {
    @Test
    void onlyMobileWebOwnerCanLookUpPdfAndKeyMustBelongToThatRecord() {
        var authorization = mock(GrowthMediaAuthorization.class);
        var mapper = mock(GrowthMediaMapper.class);
        var service = new MediaContentService(null, null, List.of());
        ReflectionTestUtils.setField(service, "growthAuthorization", authorization);
        ReflectionTestUtils.setField(service, "growthMedia", mapper);
        when(authorization.mobilePdfOwner(21, 9)).thenReturn(true);

        var request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            assertThrows(ContractProblemException.class, () -> service.mobilePdfs(21, 9L));
            MobileWebRequest.mark(request);
            assertThrows(ContractProblemException.class, () -> service.mobilePdf(21, 1, 8L));
            verifyNoInteractions(mapper);

            String key = "growth-record/retained/mobile-pdf/21/44ecd7ed-871b-4db0-92b0-a718ea6be84f.pdf";
            var pdf = new MobilePdfContent("材料.pdf", key, 160_000_000);
            when(mapper.mobilePdf(21, 1)).thenReturn(pdf,
                    new MobilePdfContent(pdf.name(), key.replace("/21/", "/22/"), pdf.sizeBytes()), null);
            assertEquals(pdf, service.mobilePdf(21, 1, 9L));
            assertThrows(ContractProblemException.class, () -> service.mobilePdf(21, 1, 9L));
            assertThrows(ContractProblemException.class, () -> service.mobilePdf(21, 1, 9L));
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
