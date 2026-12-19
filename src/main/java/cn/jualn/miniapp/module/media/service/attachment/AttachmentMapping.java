package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.module.media.entity.MediaAttachment;
import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.media.model.attachment.ReplaceAttachments;
import cn.jualn.miniapp.common.mapper.EnumConverter;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import java.util.List;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring", uses = {EnumConverter.class, cn.jualn.miniapp.module.media.model.MediaEnumMappings.class})
public interface AttachmentMapping {

    List<AttachmentMetadata> toMetadataList(List<MediaAttachment> entities);

    AttachmentMetadata toMetadata(MediaAttachment entity);

    List<AttachmentSummary> toSimpleBOList(List<MediaAttachment> entities);

    // 会对入参进行扁平化处理，item中的字段跟MediaAttachment字段有对应也能映射(仅限一级其余通过Mapping)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    MediaAttachment toMediaAttachment(AttachmentDeclaration item, Integer targetType, Long targetId);

    // Integer<->Enum mappings delegated to EnumConverter

    default List<MediaAttachment> toMediaAttachmentList(ReplaceAttachments replacement) {
        if (replacement == null || replacement.getAttachments() == null) {
            return null;
        }

        List<MediaAttachment> mediaAttachments = replacement.getAttachments().stream()
                .map(item -> toMediaAttachment(item, replacement.getTargetType().getCode(), replacement.getTargetId()))
                .collect(Collectors.toList());

        // 如果order为空，按照入参顺序设置
        for (int i = 0; i < mediaAttachments.size(); i++) {
            MediaAttachment mediaAttachment = mediaAttachments.get(i);
            if (mediaAttachment.getKind() == null && mediaAttachment.getType() != null) {
                mediaAttachment.setKind(switch (MediaType.fromCode(mediaAttachment.getType())) {
                    case URL -> "LINK";
                    case IMAGE -> "IMAGE";
                    case PDF -> "PDF";
                    case WORD -> "WORD";
                    case VIDEO -> "VIDEO";
                });
            }
            mediaAttachment.setRegistered(Boolean.TRUE);
            if (mediaAttachment.getSortOrder() == null) {
                mediaAttachment.setSortOrder(i + 1);  // 设置order，从1开始
            }
        }

        return mediaAttachments;
    }

}
