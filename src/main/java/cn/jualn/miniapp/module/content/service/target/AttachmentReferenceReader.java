package cn.jualn.miniapp.module.content.service.target;

import cn.jualn.miniapp.module.content.mapper.AttachmentReferenceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Current references across content owners. The Media owner decides deletion under the attachment lock. */
@Service
@RequiredArgsConstructor
public class AttachmentReferenceReader {
    private final AttachmentReferenceMapper mapper;

    public boolean inUse(long attachmentId) {
        return mapper.count(attachmentId) > 0;
    }
}
