package cn.jualn.miniapp.module.content.web;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.content.service.governance.ContentModeration;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetails;
import cn.jualn.miniapp.module.content.service.query.AdminContentPages;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/contents")
public class AdminContentController {

    private static final String TYPE_PATTERN = "post|comment";
    private static final String ACTION_PATTERN = "pin|unpin|feature|unfeature|take-down|restore";

    private final ContentModeration moderation;
    private final AdminContentPages pages;
    private final AdminContentDetails details;
    private final AdminContentConverter adminContentConverter;

    @GetMapping
    public ResponseEntity<AdminContentPageResponse> pageContents(@Valid AdminContentPageRequest query) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.CONTENT_READ);
        return HttpResponses.noStore(adminContentConverter.toPageResponse(
                pages.pageContents(adminContentConverter.toQuery(query))));
    }

    @GetMapping("/{type}/{id}")
    public ResponseEntity<AdminContentDetailResponse> getContentDetail(
            @PathVariable @Pattern(regexp = TYPE_PATTERN, message = "内容类型不合法") String type,
            @PathVariable @Positive(message = "内容ID必须大于0") Long id) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.CONTENT_READ);
        return HttpResponses.noStore(adminContentConverter.toDetailResponse(
                details.getContentDetail(adminContentConverter.toType(type), id)));
    }

    @PostMapping("/{type}/{id}/{action}")
    public ResponseEntity<Void> executeAction(
            @PathVariable @Pattern(regexp = TYPE_PATTERN, message = "内容类型不合法") String type,
            @PathVariable @Positive(message = "内容ID必须大于0") Long id,
            @PathVariable @Pattern(regexp = ACTION_PATTERN, message = "内容动作不合法") String action,
            @Valid @RequestBody(required = false) AdminContentActionRequest request) {
        String permission = "comment".equals(type) ? "comment:dispose" : switch (action) {
            case "pin", "unpin", "feature", "unfeature" -> "post:curate";
            default -> "post:dispose";
        };
        AdminStpUtil.STP_LOGIC.checkPermission(permission);
        moderation.executeAction(adminContentConverter.toCommand(
                AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), type, id, action, request));
        return HttpResponses.noContent();
    }
}
