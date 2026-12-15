package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.media.entity.MediaAttachment;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.http.HttpStatus;

/** Shared metadata identity and lifetime checks for ordinary and article registrations. */
public final class AttachmentReplay {
    private AttachmentReplay() {}

    public static void requireSame(MediaAttachment value, String kind, String name) {
        if (value == null || !kind.equals(value.getKind()) || !name.equals(value.getOriginalName())) {
            throw ContractProblemException.conflict("attachment-registration-conflict",
                    "Object already has different attachment metadata");
        }
    }

    public static void requireReplayable(MediaAttachment value) {
        if (Boolean.TRUE.equals(value.getDeleted())) throw gone("attachment-deleted");
        if ("CANDIDATE".equals(value.getRetention()) && !value.getExpiresAt().isAfter(now())) {
            throw gone("attachment-candidate-expired");
        }
    }

    static LocalDateTime now() {
        return LocalDateTime.now(TimeConfig.BUSINESS_ZONE).truncatedTo(ChronoUnit.MICROS);
    }

    static ContractProblemException gone(String code) {
        return new ContractProblemException(HttpStatus.GONE, "/problems/" + code,
                "Attachment registration is no longer available");
    }
}
