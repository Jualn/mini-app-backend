package cn.jualn.miniapp.module.interact.controller;

import cn.jualn.miniapp.module.interact.service.InteractionViews;
import cn.jualn.miniapp.module.interact.service.InteractionShares;
import cn.jualn.miniapp.module.interact.service.InteractionLikes;
import cn.jualn.miniapp.module.interact.service.InteractionLikeQueries;
import cn.jualn.miniapp.module.interact.service.InteractionCounts;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.web.HttpResponses;
import org.springframework.http.ResponseEntity;
import cn.jualn.miniapp.module.interact.dto.request.InteractLikeRequest;
import cn.jualn.miniapp.module.interact.dto.request.InteractShareRequest;
import cn.jualn.miniapp.module.interact.dto.request.InteractViewRequest;
import cn.jualn.miniapp.module.interact.vo.LikeCountVO;
import cn.jualn.miniapp.module.interact.vo.LikeStatusVO;
import cn.jualn.miniapp.module.interact.vo.ShareCountVO;
import cn.jualn.miniapp.module.interact.vo.ViewCountVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 互动行为控制器。
 * <p>
 * 提供点赞、分享、浏览等交互能力。
 */
@Validated
@RestController
@RequestMapping("/v1/interact")
@RequiredArgsConstructor
public class InteractController {

    private final InteractionCounts interactionCounts;
    private final InteractionLikeQueries interactionLikeQueries;
    private final InteractionLikes interactionLikes;
    private final InteractionShares interactionShares;
    private final InteractionViews interactionViews;

    /**
     * 点赞。
     *
     * @param req 点赞请求
     * @return 提交结果
     */
    @PostMapping("/like")
    public ResponseEntity<Void> like(@Valid @RequestBody InteractLikeRequest req) {
        interactionLikes.like(req.getTargetType(), req.getTargetId());
        return HttpResponses.noContent();
    }

    /**
     * 取消点赞。
     *
     * @param req 点赞请求
     * @return 提交结果
     */
    @DeleteMapping("/like")
    public ResponseEntity<Void> unlike(@Valid @RequestBody InteractLikeRequest req) {
        interactionLikes.unlike(req.getTargetType(), req.getTargetId());
        return HttpResponses.noContent();
    }

    /**
     * 查询当前登录用户是否已点赞。
     *
     * @param targetType 目标类型
     * @param targetId   目标ID
     * @return 点赞状态
     */
    @GetMapping("/liked")
    public ResponseEntity<LikeStatusVO> isLiked(@RequestParam @NotNull TargetType targetType,
                                        @RequestParam @NotNull Long targetId) {
        return HttpResponses.noStore(LikeStatusVO.builder()
                .liked(interactionLikeQueries.isLiked(targetType, targetId))
                .build());
    }

    /**
     * 查询目标点赞数量。
     *
     * @param targetType 目标类型
     * @param targetId   目标ID
     * @return 点赞数
     */
    @GetMapping("/like/count")
    public ResponseEntity<LikeCountVO> getLikeCount(@RequestParam @NotNull TargetType targetType,
                                            @RequestParam @NotNull Long targetId) {
        return HttpResponses.noStore(LikeCountVO.builder()
                .count(interactionCounts.getLikeCount(targetType, targetId))
                .build());
    }

    /**
     * 提交分享行为。
     *
     * @param req 分享请求
     * @return 提交结果
     */
    @PostMapping("/share")
    public ResponseEntity<Void> share(@Valid @RequestBody InteractShareRequest req) {
        interactionShares.share(req.getTargetType(), req.getTargetId(), req.getPlatform(), req.getAction(), req.getEventId());
        return HttpResponses.noContent();
    }

    /**
     * 查询目标分享数量。
     *
     * @param targetType 目标类型
     * @param targetId   目标ID
     * @return 分享数
     */
    @GetMapping("/share/count")
    public ResponseEntity<ShareCountVO> getShareCount(@RequestParam @NotNull TargetType targetType,
                                              @RequestParam @NotNull Long targetId) {
        return HttpResponses.noStore(ShareCountVO.builder()
                .count(interactionCounts.getShareCount(targetType, targetId))
                .build());
    }

    /**
     * 提交浏览行为。
     *
     * @param req 浏览请求
     * @return 提交结果
     */
    @PostMapping("/view")
    public ResponseEntity<Void> view(@Valid @RequestBody InteractViewRequest req) {
        interactionViews.view(req.getTargetType(), req.getTargetId());
        return HttpResponses.noContent();
    }

    /**
     * 查询目标浏览量。
     *
     * @param targetType 目标类型
     * @param targetId   目标ID
     * @return 浏览量
     */
    @GetMapping("/view/count")
    public ResponseEntity<ViewCountVO> getViewCount(@RequestParam @NotNull TargetType targetType,
                                            @RequestParam @NotNull Long targetId) {
        return HttpResponses.noStore(ViewCountVO.builder()
                .count(interactionCounts.getViewCount(targetType, targetId))
                .build());
    }
}
