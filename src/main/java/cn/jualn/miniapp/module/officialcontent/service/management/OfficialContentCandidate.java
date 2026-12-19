package cn.jualn.miniapp.module.officialcontent.service.management;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentLink;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Both a new declaration and a saved publication candidate require the same ordered media checks.
 * Media still owns locked adoption and uploader checks at the time of binding. */
final class OfficialContentCandidate {
    private OfficialContentCandidate() {}

    static List<AttachmentLink> validate(SaveOfficialContentCommand command, MediaQueries mediaQueries) {
        if (command.title() == null || command.title().isBlank() || command.title().length() > 120
                || command.body() == null || command.body().isBlank() || command.body().length() > 50000
                || command.summary() == null || command.summary().length() > 500
                || command.publisher() == null || command.publisher().isBlank() || command.publisher().length() > 120
                || command.category() == null || command.publishStatus() == null)
            invalid("#", "INVALID_VALUE", "Content fields are incomplete or too long");
        List<Long> ids = command.imageAttachmentIds();
        if (ids.size() > 20 || new HashSet<>(ids).size() != ids.size())
            invalid("#/imageAttachmentIds", "DUPLICATE_KEY", "Invalid image references");
        List<AttachmentLink> links = new ArrayList<>();
        Map<Long, AttachmentMetadata> images = mediaQueries.batchGetAttachments(ids);
        for (int i = 0; i < ids.size(); i++) {
            var image = images.get(ids.get(i));
            requireReady(image);
            if (image == null || !"IMAGE".equals(image.getKind()))
                invalid("#/imageAttachmentIds/" + i, "INVALID_REFERENCE", "Use a registered IMAGE attachment");
            links.add(new AttachmentLink(ids.get(i), i));
        }
        if (command.videoAttachmentId() != null) {
            var video = mediaQueries.batchGetAttachments(List.of(command.videoAttachmentId())).get(command.videoAttachmentId());
            requireReady(video);
            if (video == null || !"LINK".equals(video.getKind()) || ids.contains(command.videoAttachmentId()))
                invalid("#/videoAttachmentId", "INVALID_REFERENCE", "Use a registered LINK attachment for the video");
            links.add(new AttachmentLink(command.videoAttachmentId(), ids.size()));
        }
        return links;
    }

    private static void requireReady(AttachmentMetadata value) {
        if (value != null && "CANDIDATE".equals(value.getRetention())) {
            if (!value.getExpiresAt().isAfter(LocalDateTime.now(TimeConfig.BUSINESS_ZONE)))
                throw ContractProblemException.conflict("attachment-candidate-expired", "Candidate expired");
            if (!Boolean.TRUE.equals(value.getVerified()))
                throw ContractProblemException.conflict("attachment-not-ready", "Candidate has not passed technical verification");
        }
    }

    static void invalid(String pointer, String code, String detail) {
        throw ContractProblemException.validation(new ContractProblemException.Violation("body", pointer, code, detail));
    }
}
