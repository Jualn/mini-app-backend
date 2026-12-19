package cn.jualn.miniapp.module.audit.service.candidate;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.audit.api.ReserveAuditCommand;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.api.PostSafetyChecks;
import cn.jualn.miniapp.module.user.service.identity.MiniProgramIdentity;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.safety.WxMsgSecCheckRequest;
import java.util.HashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClientException;

/**
 * Candidate checks cannot mutate the effective Post. Logs/jobs are owned by audit.
 */
@Service
@RequiredArgsConstructor
public class PostSafetyCheckService implements PostSafetyChecks {
    private final WxClient wx;
    private final MiniProgramIdentity users;
    private final AuditReservationService reservations;
    private final ContentAuditLogMapper logs;

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public void check(long userId, long postId, String text, List<AttachmentDeclaration> media) {
        try {
            String openid = users.getMiniOpenid(userId);
            if (openid == null || openid.isBlank()) {
                throw unavailable();
            }
            if (text != null) {
                for (int offset = 0; offset < text.length(); ) {
                    int end = text.offsetByCodePoints(offset, Math.min(2000, text.codePointCount(offset, text.length())));
                    var response = wx.msgSecCheck(WxMsgSecCheckRequest.builder().openid(openid).content(text.substring(offset, end)).version(2).scene(3).build());
                    String suggest = response == null ? null : response.getResultSuggest();
                    if (response == null || !Integer.valueOf(0).equals(response.getErrcode())) {
                        throw unavailable();
                    }
                    // The raw response validator confirms the keyword no-hit shape and a passing content model.
                    if (!response.isVerifiedEmptyKeywordPassStructure() && response.getDetail() != null
                            && response.getDetail().stream().anyMatch(detail -> detail == null
                                    || !Integer.valueOf(0).equals(detail.getErrcode())
                                    || ("pass".equals(suggest) && !"pass".equals(detail.getSuggest())))) {
                        throw unavailable();
                    }
                    if ("risky".equals(suggest) || "reject".equals(suggest)) {
                        throw rejected();
                    }
                    if (!"pass".equals(suggest)) {
                        throw unavailable();
                    }
                    offset = end;
                }
            }
            if (media.isEmpty()) {
                return;
            }
            // Video media are checked through the COS video audit pipeline.
            // The real-time WeChat safety check only proves IMAGE safety.
            var imageMedia = media.stream().filter(m -> m.getType() == MediaType.IMAGE).toList();
            if (imageMedia.isEmpty()) {
                return;
            }
            var reserved = reservations.reserveAuditLogs(ReserveAuditCommand.builder().auditScene(AuditScene.POST_EDIT).targetId(postId)
                    .mediaItems(imageMedia.stream().map(m -> ReserveAuditCommand.MediaItem.builder().mediaType(m.getType()).mediaUrl(m.getUrl()).build()).toList()).build());
            if (reserved == null || reserved.getMediaItems() == null || reserved.getMediaItems().size() != imageMedia.size()) {
                throw unavailable();
            }
            var ids = reserved.getMediaItems().stream().map(m -> m.getAuditLogId()).toList();
            if (ids.contains(null) || new HashSet<>(ids).size() != ids.size()) {
                throw unavailable();
            }
            long deadline = System.nanoTime() + 10_000_000_000L;
            do {
                boolean pass = true;
                for (Long id : ids) {
                    var log = logs.selectById(id);
                    if (log == null || !Long.valueOf(postId).equals(log.getTargetId()) || !Integer.valueOf(AuditScene.POST_EDIT.getCode()).equals(log.getTargetType())) {
                        throw unavailable();
                    }
                    if (Integer.valueOf(AuditStatus.REJECT.getCode()).equals(log.getFinalResult())) {
                        throw rejected();
                    }
                    pass &= Integer.valueOf(AuditStatus.PASS.getCode()).equals(log.getFinalResult());
                }
                if (pass) {
                    return;
                }
                if (System.nanoTime() >= deadline) {
                    throw unavailable();
                }
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw unavailable();
                }
            } while (true);
        } catch (ContractProblemException | WebClientException failure) {
            if (failure instanceof ContractProblemException problem
                    && ("/problems/post-content-rejected".equals(problem.getType())
                    || "/problems/post-safety-check-unavailable".equals(problem.getType()))) throw problem;
            var problem = unavailable();
            problem.initCause(failure);
            throw problem;
        }
    }

    private ContractProblemException unavailable() {
        return PostProblems.problem(HttpStatus.SERVICE_UNAVAILABLE, "post-safety-check-unavailable", "Safety checks unavailable; previous content retained");
    }

    private ContractProblemException rejected() {
        return PostProblems.problem(HttpStatus.UNPROCESSABLE_ENTITY, "post-content-rejected", "Content rejected; previous content retained");
    }
}
