package cn.jualn.miniapp.module.audit.service.history;

import cn.jualn.miniapp.module.audit.mapper.AttachmentHistoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Media checks retained audit evidence before removing an attachment. */
@Service
@RequiredArgsConstructor
public class AttachmentHistoryReader {
    private final AttachmentHistoryMapper mapper;

    public boolean retained(long id, String url) {
        return mapper.retained(id, url.replace("\\","\\\\").replace("%","\\%").replace("_","\\_"));
    }
}
